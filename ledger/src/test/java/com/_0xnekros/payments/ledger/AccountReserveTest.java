package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Account's rule for a hold on itself, with available handed in:
 *   DECISION      refused if available < amount; OPEN, or CLOSING for a PAYOUT only
 *   FACT,         never refused, whatever the status or the money (T3 line 3)
 *   CORRECTION
 *   RAISE         nothing to reserve: IllegalArgumentException
 * An amount or available in another currency is a caller's bug: IllegalArgumentException.
 */
class AccountReserveTest {

    record Case(String name, AccountStatus status, TransferType type, String amount, String available, boolean reserved) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<Case> cases() {
        return Stream.of(
            new Case("OPEN payout of 40 from 50", AccountStatus.OPEN, TransferType.PAYOUT, "40", "50", true),
            new Case("OPEN payout of all 50", AccountStatus.OPEN, TransferType.PAYOUT, "50", "50", true),
            new Case("OPEN payout of 60 from 50", AccountStatus.OPEN, TransferType.PAYOUT, "60", "50", false),
            new Case("OPEN transfer of 20 from 50", AccountStatus.OPEN, TransferType.MERCHANT_TRANSFER, "20", "50", true),
            new Case("OPEN monthly fee of 60 from 50", AccountStatus.OPEN, TransferType.MONTHLY_FEE, "60", "50", false),
            new Case("OPEN assignment of 12 from 12", AccountStatus.OPEN, TransferType.UNIDENTIFIED_ASSIGNMENT, "12", "12", true),
            new Case("CLOSING payout of exactly the rest", AccountStatus.CLOSING, TransferType.PAYOUT, "50", "50", true),
            new Case("CLOSING payout of part of it", AccountStatus.CLOSING, TransferType.PAYOUT, "40", "50", true),
            new Case("CLOSING payout of more than available", AccountStatus.CLOSING, TransferType.PAYOUT, "60", "50", false),
            new Case("CLOSING transfer of all of it", AccountStatus.CLOSING, TransferType.MERCHANT_TRANSFER, "50", "50", false),
            new Case("CLOSING monthly fee", AccountStatus.CLOSING, TransferType.MONTHLY_FEE, "5", "50", false),
            new Case("CLOSED payout", AccountStatus.CLOSED, TransferType.PAYOUT, "10", "50", false),
            new Case("OPEN reorg with nothing available", AccountStatus.OPEN, TransferType.REORG_REVERSAL, "50", "0", true),
            new Case("CLOSED reorg", AccountStatus.CLOSED, TransferType.REORG_REVERSAL, "50", "0", true),
            new Case("CLOSING correction past available", AccountStatus.CLOSING, TransferType.MISTAKE_REVERSAL, "30", "10", true)
        );
    }

    static Account merchant(AccountStatus status) {
        return Account.restore(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE, status);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void reserve_decides_from_status_type_and_available(Case c) {
        Account m = merchant(c.status());
        TransferId id = TransferId.newId();
        Reservation r = m.reserve(id, c.type(), usdc(c.amount()), usdc(c.available()));
        if (c.reserved()) {
            Reservation.Reserved ok = assertInstanceOf(Reservation.Reserved.class, r, c.name());
            assertEquals(Hold.active(id, m.id(), usdc(c.amount())), ok.hold());
        } else {
            Reservation.Refused no = assertInstanceOf(Reservation.Refused.class, r, c.name());
            assertFalse(no.reason().isBlank(), "a refusal says why");
        }
    }

    @Test
    void reserving_changes_nothing_on_the_account() {
        Account m = merchant(AccountStatus.OPEN);
        m.reserve(TransferId.newId(), TransferType.PAYOUT, usdc("40"), usdc("50"));
        assertEquals(AccountStatus.OPEN, m.status());
    }

    @Test
    void a_raise_has_nothing_to_reserve() {
        Account m = merchant(AccountStatus.OPEN);
        assertThrows(IllegalArgumentException.class,
            () -> m.reserve(TransferId.newId(), TransferType.DEPOSIT, usdc("10"), usdc("0")));
    }

    @ParameterizedTest
    @EnumSource(value = TransferType.class, names = {"PAYOUT", "REORG_REVERSAL", "MISTAKE_REVERSAL"})
    void a_wrong_currency_is_never_held(TransferType type) {
        Account m = merchant(AccountStatus.OPEN);
        TransferId id = TransferId.newId();
        assertThrows(IllegalArgumentException.class, () -> m.reserve(id, type, eurc("50"), usdc("50")), "amount");
        assertThrows(IllegalArgumentException.class, () -> m.reserve(id, type, usdc("50"), eurc("50")), "available");
    }

    @Test
    void the_status_is_the_reason_even_when_the_money_is_short_too() {
        assertRefusedBecause("closed",
            merchant(AccountStatus.CLOSED).reserve(TransferId.newId(), TransferType.PAYOUT, usdc("60"), usdc("50")));
        assertRefusedBecause("closing",
            merchant(AccountStatus.CLOSING).reserve(TransferId.newId(), TransferType.MERCHANT_TRANSFER, usdc("60"), usdc("50")));
    }

    private static void assertRefusedBecause(String word, Reservation r) {
        String reason = assertInstanceOf(Reservation.Refused.class, r).reason();
        assertTrue(reason.contains(word), reason);
    }

    @Test
    void a_null_argument_is_named() {
        Account m = merchant(AccountStatus.OPEN);
        TransferId id = TransferId.newId();
        TransferType payout = TransferType.PAYOUT;
        assertNamesNull("transferId", () -> m.reserve(null, payout, usdc("40"), usdc("50")));
        assertNamesNull("transferType", () -> m.reserve(id, null, usdc("40"), usdc("50")));
        assertNamesNull("amount", () -> m.reserve(id, payout, null, usdc("50")));
        assertNamesNull("available", () -> m.reserve(id, payout, usdc("40"), null));
    }

    private static void assertNamesNull(String name, Executable call) {
        assertEquals(name, assertThrows(NullPointerException.class, call).getMessage());
    }

    @Test
    void restore_rebuilds_every_field() {
        AccountId id = AccountId.newId();
        Account m = Account.restore(id, Currency.EURC, AccountPurpose.UNIDENTIFIED_PAYABLE, AccountStatus.CLOSING);
        assertEquals(id, m.id());
        assertEquals(Currency.EURC, m.currency());
        assertEquals(AccountPurpose.UNIDENTIFIED_PAYABLE, m.purpose());
        assertEquals(AccountStatus.CLOSING, m.status());
    }
}
