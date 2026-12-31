package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Ledger.run: all the steps a posting needs, and no hold left behind when one of them fails. */
class LedgerRunTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;
    final Transfer d1 = t.deposit(a.m, "50.00", "0xa1");

    @Test
    void a_run_posts_and_leaves_no_active_hold() {
        TransferId p = TransferId.newId();
        Transfer posted = ledger.run(p, t.payout(a.m, "40.00"));
        assertEquals(p, posted.id());
        assertTrue(t.transfers.exists(p));
        assertTrue(t.accounts.activeHolds(a.m.id()).isEmpty());
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void a_refused_run_says_why_and_posts_nothing() {
        TransferId p = TransferId.newId();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> ledger.run(p, t.payout(a.m, "60.00")));
        assertTrue(e.getMessage().contains("Balance is not enough"), e.getMessage());
        assertFalse(t.transfers.exists(p));
        assertEquals(usdc("50.00"), t.available(a.m));
    }

    @Test
    void a_second_reorg_of_the_same_deposit_fails_and_gives_its_hold_back() {
        ledger.run(TransferId.newId(), new Reversal(d1, ReversalReason.REORG));
        assertThrows(IllegalStateException.class,
            () -> ledger.run(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertTrue(t.accounts.activeHolds(a.m.id()).isEmpty());
        assertEquals(usdc("0"), t.available(a.m));
    }

    @Test
    void a_fee_withdrawal_runs_with_a_company_hold_and_no_merchant_hold() {
        t.run(t.topUp("10.00"));   // M's 50.00 isn't the company's to withdraw
        TransferId w = TransferId.newId();
        ledger.run(w, new FeeWithdrawal(a.companyWallet, a.custody, usdc("10.00")));
        assertTrue(t.transfers.exists(w));
        assertTrue(t.accounts.hold(w).isEmpty());
        assertEquals(HoldStatus.RELEASED, t.treasury.hold(w).orElseThrow().status());
    }

    // ---- a retried request (same transfer id) ----

    @Test
    void a_post_retried_returns_the_same_transfer_and_writes_nothing() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        ledger.reserve(p, payout);
        Transfer first = ledger.post(p, payout);
        assertSame(first, ledger.post(p, payout));
        assertEquals(usdc("10.00"), t.balance(a.m));
    }

    @Test
    void a_run_retried_after_its_post_finishes_the_release() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        ledger.reserve(p, payout);
        ledger.post(p, payout);                     // the process stopped here, before release
        assertEquals(p, ledger.run(p, payout).id());
        assertEquals(HoldStatus.RELEASED, t.accounts.hold(p).orElseThrow().status());
        assertEquals(usdc("10.00"), t.balance(a.m));
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void a_run_retried_after_it_finished_returns_the_same_transfer() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        Transfer first = ledger.run(p, payout);
        assertSame(first, ledger.run(p, payout));
        assertEquals(usdc("10.00"), t.balance(a.m));
    }

    @Test
    void the_same_transfer_id_for_another_posting_is_refused() {
        TransferId p = TransferId.newId();
        ledger.run(p, t.payout(a.m, "40.00"));
        assertThrows(IllegalStateException.class, () -> ledger.run(p, t.payout(a.m, "5.00")));
        assertThrows(IllegalStateException.class, () -> ledger.post(p, t.payout(a.m, "5.00")));
        assertEquals(usdc("10.00"), t.balance(a.m));
    }
}
