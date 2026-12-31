package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Ledger.reserve alone: which account is held, for how much, and what a retry does.
 * Deposits go straight into the transfers store, so nothing here needs post or run.
 * Every test starts from M with 50.00.
 */
class LedgerReserveTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;
    final Transfer d1 = deposit("50.00", "0", "0xa1");

    Transfer deposit(String gross, String fee, String txHash) {
        Transfer d = new Deposit(a.custody, a.m, a.fees, usdc(gross), usdc(fee), txHash).toTransfer(TransferId.newId());
        t.transfers.append(d);
        return d;
    }

    static Hold held(Reservation r) {
        return assertInstanceOf(Reservation.Reserved.class, r).hold();
    }

    static void refused(Reservation r) {
        assertInstanceOf(Reservation.Refused.class, r);
    }

    @Test
    void a_payout_holds_amount_plus_fee_on_the_merchant() {
        TransferId p = TransferId.newId();
        Hold hold = held(ledger.reserve(p, t.payout(a.m, "40.00", "0.50")));
        assertEquals(Hold.active(p, a.m.id(), usdc("40.50")), hold);
        assertEquals(List.of(hold), t.accounts.activeHolds(a.m.id()));
    }

    @Test
    void a_merchant_transfer_holds_on_the_sender_only() {
        held(ledger.reserve(TransferId.newId(), new MerchantTransfer(a.m, a.n, usdc("30.00"))));
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
        assertTrue(t.accounts.activeHolds(a.n.id()).isEmpty());
    }

    @Test
    void the_loser_of_a_race_decides_again_and_is_refused() {
        t.accounts.beforeNextCheckedSave(() -> held(ledger.reserve(TransferId.newId(), t.payout(a.m, "40.00"))));
        refused(ledger.reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(1, t.accounts.conflicts());
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
    }

    @Test
    void it_gives_up_after_3_retries() {
        TransferId p = TransferId.newId();
        conflictOnEverySave();
        assertThrows(StaleVersionException.class, () -> ledger.reserve(p, t.payout(a.m, "10.00")));
        assertEquals(4, t.accounts.conflicts(), "the first try and 3 retries");
        assertTrue(t.accounts.hold(p).isEmpty());
    }

    private void conflictOnEverySave() {
        t.accounts.beforeNextCheckedSave(() -> {
            t.accounts.bumpWithHold(a.m.id(), Hold.active(TransferId.newId(), a.m.id(), usdc("0.01")));
            conflictOnEverySave();
        });
    }

    @Test
    void a_reorg_is_held_past_available_and_never_conflicts() {
        held(ledger.reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        long before = t.accounts.version(a.m.id());
        Hold hold = held(ledger.reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertEquals(usdc("50.00"), hold.amount());
        assertEquals(before + 1, t.accounts.version(a.m.id()));
        assertEquals(0, t.accounts.conflicts());
    }

    @Test
    void a_reorg_of_a_deposit_with_a_fee_holds_only_the_merchants_part() {
        Transfer d2 = deposit("20.00", "0.50", "0xa2");   // reversing it debits M 19.50 and fees 0.50
        Hold hold = held(ledger.reserve(TransferId.newId(), new Reversal(d2, ReversalReason.REORG)));
        assertEquals(a.m.id(), hold.account());
        assertEquals(usdc("19.50"), hold.amount());
        assertTrue(t.accounts.activeHolds(a.fees.id()).isEmpty());
    }

    @Test
    void the_same_request_twice_is_one_hold() {
        TransferId p = TransferId.newId();
        Hold first = held(ledger.reserve(p, t.payout(a.m, "40.00")));
        long version = t.accounts.version(a.m.id());
        assertEquals(first, held(ledger.reserve(p, t.payout(a.m, "40.00"))));
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
        assertEquals(version, t.accounts.version(a.m.id()), "writes nothing");
    }

    @Test
    void a_used_transfer_id_is_refused_for_another_amount_or_after_release() {
        TransferId p = TransferId.newId();
        held(ledger.reserve(p, t.payout(a.m, "40.00")));
        refused(ledger.reserve(p, t.payout(a.m, "30.00")));
        t.accounts.release(p);
        refused(ledger.reserve(p, t.payout(a.m, "40.00")));
    }

    @Test
    void a_transfer_that_only_raises_company_money_has_nothing_to_reserve() {
        assertThrows(IllegalArgumentException.class, () -> ledger.reserve(TransferId.newId(),
            new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("0"), "0xa9")));
        Transfer withdrawal = t.withdrawal("10").toTransfer(TransferId.newId());
        t.transfers.append(withdrawal);
        assertThrows(IllegalArgumentException.class,
            () -> ledger.reserve(TransferId.newId(), TestLedger.mistake(withdrawal)));
    }
}
