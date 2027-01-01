package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * Closing, as designed in T5 (18-21 Dec):
 *   OPEN -> CLOSING     no conditions; changes the version, so decisions loaded before it decide again
 *   CLOSING             only payouts: the account drains to 0, in one payout or several
 *   CLOSING -> CLOSED   only with balance 0 and no hold counting
 *   deposits and facts  never read the status
 * Every test starts from M with 50.00.
 */
class AccountClosingTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;

    final Transfer d1;

    AccountClosingTest() {
        d1 = t.deposit(a.m, "50.00", "0xa1");
    }

    @Test
    void closing_refuses_everything_but_payouts() {
        ledger.startClosing(a.m.id());
        assertEquals(AccountStatus.CLOSING, ledger.status(a.m.id()));
        assertInstanceOf(Reservation.Refused.class, ledger.reserve(TransferId.newId(), new MerchantTransfer(a.m, a.n, usdc("10.00"))));
        assertInstanceOf(Reservation.Refused.class, ledger.reserve(TransferId.newId(), new MonthlyFee(a.m, a.fees, usdc("1.00"))));
        ledger.run(TransferId.newId(), t.payout(a.m, "10.00"));           // part of it
        ledger.run(TransferId.newId(), t.payout(a.m, "39.50", "0.50"));   // the rest, fee included
        ledger.finishClosing(a.m.id());
        assertEquals(AccountStatus.CLOSED, ledger.status(a.m.id()));
    }

    @Test
    void start_closing_landing_before_the_save_makes_it_decide_again() {
        t.accounts.beforeNextCheckedSave(() -> ledger.startClosing(a.m.id()));
        assertInstanceOf(Reservation.Refused.class, ledger.reserve(TransferId.newId(), new MerchantTransfer(a.m, a.n, usdc("10.00"))));
        assertEquals(1, t.accounts.conflicts());
    }

    @Test
    void closing_waits_for_holds_and_for_balance_0() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        assertInstanceOf(Reservation.Reserved.class, ledger.reserve(p, payout));
        ledger.startClosing(a.m.id());
        assertThrows(IllegalStateException.class, () -> ledger.finishClosing(a.m.id()), "a hold still counts");
        ledger.post(p, payout);
        ledger.release(p);
        assertThrows(IllegalStateException.class, () -> ledger.finishClosing(a.m.id()), "balance is 10.00");
        ledger.run(TransferId.newId(), t.payout(a.m, "10.00"));
        ledger.finishClosing(a.m.id());
        assertEquals(AccountStatus.CLOSED, ledger.status(a.m.id()));
    }

    @Test
    void closing_waits_for_a_facts_hold_even_at_balance_0() {
        // M paid out everything, then a reorg of D1 is reserved but not posted yet: balance 0, 50 held
        ledger.startClosing(a.m.id());
        ledger.run(TransferId.newId(), t.payout(a.m, "50.00"));
        assertInstanceOf(Reservation.Reserved.class, ledger.reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertEquals(usdc("0"), t.balance(a.m));
        assertThrows(IllegalStateException.class, () -> ledger.finishClosing(a.m.id()), "the reorg's hold still counts");
    }

    @Test
    void a_facts_hold_landing_before_the_save_stops_the_closing() {
        ledger.startClosing(a.m.id());
        ledger.run(TransferId.newId(), t.payout(a.m, "50.00"));
        t.accounts.beforeNextCheckedSave(() -> ledger.reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertThrows(IllegalStateException.class, () -> ledger.finishClosing(a.m.id()));
        assertEquals(1, t.accounts.conflicts());
        assertEquals(AccountStatus.CLOSING, ledger.status(a.m.id()));
    }

    @Test
    void only_an_open_account_starts_closing_and_only_a_closing_one_finishes() {
        assertThrows(IllegalStateException.class, () -> ledger.finishClosing(a.m.id()), "OPEN -> CLOSED skips CLOSING");
        ledger.startClosing(a.m.id());
        assertThrows(IllegalStateException.class, () -> ledger.startClosing(a.m.id()), "already CLOSING");
        assertEquals(AccountStatus.CLOSING, ledger.status(a.m.id()));
    }

    @Test
    void a_deposit_and_a_reorg_after_closed_still_go_through() {
        ledger.startClosing(a.m.id());
        ledger.run(TransferId.newId(), t.payout(a.m, "50.00"));
        ledger.finishClosing(a.m.id());
        Transfer late = t.deposit(a.m, "20.00", "0xa2");
        assertEquals(usdc("20.00"), t.balance(a.m), "found later by the closed-with-money check (T10)");
        ledger.run(TransferId.newId(), new Reversal(late, ReversalReason.REORG));
        assertEquals(usdc("0"), t.balance(a.m));
        assertEquals(AccountStatus.CLOSED, ledger.status(a.m.id()));
    }
}
