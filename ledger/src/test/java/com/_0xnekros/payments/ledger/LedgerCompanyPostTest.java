package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Posting what touches company money, running it in one call, and using a transfer id again. */
class LedgerCompanyPostTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;

    private TransferId held(Posting posting) {
        TransferId id = TransferId.newId();
        held(id, posting);
        return id;
    }

    private void held(TransferId id, Posting posting) {
        Reservation r = ledger.reserve(id, posting);
        assertFalse(r instanceof Reservation.Refused, () -> "expected a hold, got " + r);
    }

    private void refused(TransferId id, Posting posting) {
        assertInstanceOf(Reservation.Refused.class, ledger.reserve(id, posting));
    }

    private void assertPostRefused(TransferId id, Posting posting) {
        assertThrows(IllegalStateException.class, () -> ledger.post(id, posting));
        assertFalse(t.transfers.exists(id));
    }

    private void assertCompanyAvailable(String expected) {
        assertEquals(usdc(expected), t.companyAvailable(), "company available");
    }

    private List<CompanyHold> companyHolds() {
        return t.treasury.activeHolds(Currency.USDC);
    }

    // ---- posting needs its own hold ----

    @Test
    void what_spends_or_credits_an_owed_account_cant_be_posted_without_a_reserve() {
        // break: post-without-reserve (the withdrawal of 60 would end at -10)
        Transfer topUp = t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        assertPostRefused(TransferId.newId(), t.withdrawal("60"));
        assertPostRefused(TransferId.newId(), t.withdrawal("10"));      // even when it would fit
        assertPostRefused(TransferId.newId(), t.credit(a.n, "10"));
        assertPostRefused(TransferId.newId(), t.cover(a.m, "60"));      // spends 0, credits M
        assertPostRefused(TransferId.newId(), TestLedger.mistake(topUp));
        t.assertBooks("80", "30", "-60", "50");
    }

    @Test
    void a_merchant_hold_alone_is_not_enough_to_credit_another_merchant() {
        // break: post-without-reserve
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        TransferId id = TransferId.newId();
        t.accounts.bumpWithHold(a.n.id(), Hold.active(id, a.n.id(), usdc("30")));
        assertPostRefused(id, t.transfer(a.n, a.m, "30"));
        t.assertBooks("100", "50", "30", "20");
    }

    @Test
    void a_company_hold_alone_is_not_enough_to_debit_a_merchant() {
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        TransferId id = TransferId.newId();
        Posting transfer = t.transfer(a.n, a.m, "30");
        t.treasury.bumpWithHold(CompanyHold.active(transfer.toTransfer(id)));
        assertPostRefused(id, transfer);
        t.assertBooks("100", "50", "30", "20");
    }

    @Test
    void a_released_company_hold_is_not_enough() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = held(t.withdrawal("30"));
        ledger.release(id);
        assertPostRefused(id, t.withdrawal("30"));
        t.assertBooks("80", "30", "-60", "50");
    }

    @Test
    void a_payout_already_sent_posts_after_a_reorg_took_its_money() {
        // break: post-needs-company-hold (custody would stay 100 while the chain has 50)
        Transfer h2 = t.start150_80_50();
        t.assertBooks("150", "80", "50", "20");
        Posting payout = t.payout(a.m, "50");
        TransferId id = held(payout);
        assertTrue(t.treasury.hold(id).isEmpty(), "spends 0: a merchant hold only");
        t.run(TestLedger.reorg(h2));
        t.assertBooks("100", "80", "0", "20");
        ledger.post(id, payout);
        ledger.release(id);
        t.assertBooks("50", "80", "-50", "-30");
    }

    // ---- run ----

    @Test
    void run_reserves_posts_and_releases_a_withdrawal() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = TransferId.newId();
        ledger.run(id, t.withdrawal("30"));
        assertEquals(HoldStatus.RELEASED, t.treasury.hold(id).orElseThrow().status());
        t.assertBooks("50", "30", "-60", "20");
        assertCompanyAvailable("20");
    }

    @Test
    void a_mistake_reversal_of_a_withdrawal_needs_no_hold() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Transfer withdrawal = t.run(t.withdrawal("20"));
        t.assertBooks("60", "30", "-60", "30");
        long version = t.treasuryVersion();
        Posting reversal = TestLedger.mistake(withdrawal);
        assertThrows(IllegalArgumentException.class, () -> ledger.reserve(TransferId.newId(), reversal));
        TransferId id = TransferId.newId();
        ledger.run(id, reversal);
        assertTrue(t.treasury.hold(id).isEmpty());
        assertEquals(version, t.treasuryVersion());
        t.assertBooks("80", "30", "-60", "50");
    }

    @Test
    void a_second_reorg_of_the_same_deposit_gives_back_both_holds() {
        Transfer h1 = t.start140_30_0();
        t.assertBooks("140", "30", "0", "110");
        t.run(TestLedger.reorg(h1));
        t.assertBooks("80", "30", "-60", "50");
        assertThrows(IllegalStateException.class, () -> t.run(TestLedger.reorg(h1)));
        assertTrue(t.accounts.activeHolds(a.m.id()).isEmpty());
        assertTrue(companyHolds().isEmpty());
        t.assertBooks("80", "30", "-60", "50");
        assertCompanyAvailable("50");
    }

    // ---- the same id with the same transfer changes nothing ----

    @Test
    void a_run_called_again_after_a_timeout_posts_once() {
        // break: no-idempotency (a second hold would never post, and available be -10)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        TransferId id = TransferId.newId();
        Transfer first = ledger.run(id, t.withdrawal("30"));
        assertSame(first, ledger.run(id, t.withdrawal("30")));
        assertSame(first, ledger.post(id, t.withdrawal("30")));
        assertEquals(version + 1, t.treasuryVersion());
        assertTrue(companyHolds().isEmpty());
        t.assertBooks("50", "30", "-60", "20");
        assertCompanyAvailable("20");
    }

    @Test
    void a_run_called_again_after_its_post_finishes_the_release() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Posting withdrawal = t.withdrawal("30");
        TransferId id = held(withdrawal);
        Transfer posted = ledger.post(id, withdrawal);   // the process stopped here, before release
        assertSame(posted, ledger.run(id, withdrawal));
        assertTrue(companyHolds().isEmpty());
        t.assertBooks("50", "30", "-60", "20");
        assertCompanyAvailable("20");
    }

    @Test
    void reserving_a_withdrawal_twice_gives_back_the_same_hold() {
        // break: no-idempotency
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = TransferId.newId();
        Reservation first = ledger.reserve(id, t.withdrawal("30"));
        assertInstanceOf(Reservation.CompanyReserved.class, first);
        long version = t.treasuryVersion();
        assertEquals(first, ledger.reserve(id, t.withdrawal("30")));
        assertEquals(version, t.treasuryVersion(), "writes nothing");
        assertEquals(1, companyHolds().size());
        assertCompanyAvailable("20");
    }

    @Test
    void reserving_a_merchant_transfer_twice_writes_neither_hold_again() {
        // break: no-idempotency
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        TransferId id = TransferId.newId();
        Reservation first = ledger.reserve(id, t.transfer(a.n, a.m, "30"));
        assertInstanceOf(Reservation.Reserved.class, first);
        long nVersion = t.accounts.version(a.n.id());
        long version = t.treasuryVersion();
        assertEquals(first, ledger.reserve(id, t.transfer(a.n, a.m, "30")));
        assertEquals(nVersion, t.accounts.version(a.n.id()));
        assertEquals(version, t.treasuryVersion());
        assertEquals(1, t.accounts.activeHolds(a.n.id()).size());
        assertEquals(1, companyHolds().size());
    }

    @Test
    void the_same_withdrawal_racing_itself_is_one_hold() {
        // break: no-idempotency
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = TransferId.newId();
        t.treasury.beforeNextCheckedSave(() -> held(id, t.withdrawal("30")));
        held(id, t.withdrawal("30"));   // conflicted, decided again, found its own hold
        assertEquals(1, t.treasury.conflicts());
        assertEquals(1, companyHolds().size());
        assertCompanyAvailable("20");
    }

    // ---- the same id with another transfer is refused, and the first request keeps its holds ----

    @Test
    void a_reused_id_never_releases_the_first_payouts_hold() {
        // break: release-by-id-on-refusal (M would reserve and pay out 50 again, and end at -50)
        t.deposit(a.m, "50", "0xa1");
        t.assertBooks("50", "0", "50", "0");
        Posting payout = t.payout(a.m, "50");
        TransferId t1 = held(payout);
        refused(t1, t.payout(a.m, "40"));
        assertThrows(IllegalStateException.class, () -> ledger.run(t1, t.payout(a.m, "40")));
        assertEquals(List.of(Hold.active(t1, a.m.id(), usdc("50"))), t.accounts.activeHolds(a.m.id()));
        assertEquals(usdc("0"), t.available(a.m));
        refused(TransferId.newId(), t.payout(a.m, "50"));
        ledger.post(t1, payout);
        ledger.release(t1);
        t.assertBooks("0", "0", "0", "0");
    }

    @Test
    void a_reused_id_never_releases_the_first_withdrawals_hold() {
        // break: release-by-id-on-refusal
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = held(t.withdrawal("30"));
        refused(id, t.withdrawal("10"));
        refused(id, t.cover(a.m, "30"));   // same amount, other legs
        assertThrows(IllegalStateException.class, () -> ledger.run(id, t.withdrawal("10")));
        assertPostRefused(id, t.withdrawal("10"));
        assertEquals(1, companyHolds().size());
        assertCompanyAvailable("20");
        ledger.post(id, t.withdrawal("30"));
        assertThrows(IllegalStateException.class, () -> ledger.post(id, t.withdrawal("10")));
        t.assertBooks("50", "30", "-60", "20");
    }

    @Test
    void an_id_held_by_a_withdrawal_is_refused_for_a_merchant_transfer_and_a_payout() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = held(t.withdrawal("30"));
        refused(id, t.transfer(a.n, a.m, "10"));
        refused(id, t.payout(a.n, "10"));
        assertTrue(t.accounts.hold(id).isEmpty(), "refused by the company part: no merchant hold either");
        assertEquals(usdc("30"), t.available(a.n));
        assertEquals(1, companyHolds().size());
        assertCompanyAvailable("20");
    }

    @Test
    void an_id_whose_hold_was_released_is_refused() {
        // As for merchant holds: a released hold sets nothing aside, so it can't be handed out again.
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = held(t.withdrawal("30"));
        ledger.release(id);
        refused(id, t.withdrawal("30"));
        assertCompanyAvailable("50");
        assertTrue(companyHolds().isEmpty());
    }
}
