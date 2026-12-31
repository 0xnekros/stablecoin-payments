package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** What the Treasury port promises, and the read added to Accounts. */
class InMemoryTreasuryTest {

    final TestAccounts a = new TestAccounts();
    final InMemoryTreasury treasury = new InMemoryTreasury();
    final CompanyMoney companyMoney = new CompanyMoney(Currency.USDC);

    InMemoryTreasuryTest() {
        treasury.open(companyMoney);
    }

    private CompanyHold hold(TransferId id, String amount) {
        Transfer transfer = new FeeWithdrawal(a.companyWallet, a.custody, usdc(amount)).toTransfer(id);
        return new CompanyHold(id, Currency.USDC, transfer.entries(), HoldStatus.ACTIVE);
    }

    @Test
    void it_opens_once_per_currency_at_version_1() {
        assertEquals(new Treasury.Loaded(companyMoney, 1), treasury.load(Currency.USDC));
        assertThrows(IllegalStateException.class, () -> treasury.open(companyMoney));
    }

    @Test
    void a_currency_never_opened_fails_like_an_unknown_account() {
        Class<? extends RuntimeException> unknownAccount =
            assertThrows(RuntimeException.class, () -> new InMemoryAccounts().load(AccountId.newId())).getClass();
        assertThrowsExactly(unknownAccount, () -> treasury.load(Currency.EURC));
    }

    @Test
    void a_checked_save_writes_the_hold_and_the_version_together() {
        CompanyHold hold = hold(TransferId.newId(), "30");
        treasury.saveWithHold(companyMoney, 1, hold);
        assertEquals(2, treasury.version(Currency.USDC));
        assertEquals(List.of(hold), treasury.activeHolds(Currency.USDC));
        assertEquals(Optional.of(hold), treasury.hold(hold.transferId()));
        assertTrue(treasury.activeHolds(Currency.EURC).isEmpty());
    }

    @Test
    void a_stale_save_writes_nothing_and_is_checked_before_the_duplicate() {
        TransferId id = TransferId.newId();
        treasury.saveWithHold(companyMoney, 1, hold(id, "30"));
        assertThrows(StaleVersionException.class, () -> treasury.saveWithHold(companyMoney, 1, hold(id, "30")));
        assertThrows(IllegalStateException.class, () -> treasury.saveWithHold(companyMoney, 2, hold(id, "30")));
        assertEquals(1, treasury.conflicts());
        assertEquals(2, treasury.version(Currency.USDC));
        assertEquals(1, treasury.activeHolds(Currency.USDC).size());
    }

    @Test
    void a_bump_never_conflicts_but_refuses_a_duplicate() {
        TransferId id = TransferId.newId();
        treasury.bumpWithHold(hold(id, "30"));
        assertEquals(2, treasury.version(Currency.USDC));
        assertThrows(IllegalStateException.class, () -> treasury.bumpWithHold(hold(id, "30")));
        assertEquals(2, treasury.version(Currency.USDC));
        assertEquals(0, treasury.conflicts());
    }

    @Test
    void release_leaves_the_version_alone_and_may_be_repeated() {
        TransferId id = TransferId.newId();
        treasury.release(id);   // unknown: nothing happens
        treasury.bumpWithHold(hold(id, "30"));
        treasury.release(id);
        treasury.release(id);
        assertTrue(treasury.activeHolds(Currency.USDC).isEmpty());
        assertEquals(HoldStatus.RELEASED, treasury.hold(id).orElseThrow().status());
        assertEquals(2, treasury.version(Currency.USDC));
    }

    @Test
    void all_accounts_of_a_currency() {
        InMemoryAccounts accounts = new InMemoryAccounts();
        a.all().forEach(accounts::open);
        assertEquals(List.of(a.eurMerchant), accounts.all(Currency.EURC));
        assertEquals(a.all().stream().filter(x -> x.currency() == Currency.USDC).collect(Collectors.toSet()),
            Set.copyOf(accounts.all(Currency.USDC)));
    }
}
