package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * The merchant guard through the Ledger: reserve -> post -> release (ADR 2, T8 23-25 Dec).
 * A race = a competing write landing between this request's load and its save, through
 * InMemoryAccounts.beforeNextCheckedSave. One thread, no timing.
 * Every test starts from M with 50.00, from deposit D1 (fee 0).
 */
class LedgerHoldsTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;
    final Transfer d1 = t.deposit(a.m, "50.00", "0xa1");

    Reservation reserve(TransferId id, Posting posting) {
        return ledger.reserve(id, posting);
    }

    static Reservation.Reserved reserved(Reservation r) {
        return assertInstanceOf(Reservation.Reserved.class, r);
    }

    static Reservation.Refused refused(Reservation r) {
        return assertInstanceOf(Reservation.Refused.class, r);
    }

    // ---- the race (ADR 2 Confirmation 1) ----

    @Test
    void two_payouts_of_40_from_the_same_50_only_one_is_held() {
        TransferId p1 = TransferId.newId(), p2 = TransferId.newId();
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(p1, t.payout(a.m, "40.00"))));
        refused(reserve(p2, t.payout(a.m, "40.00")));   // decided from 50, conflicted, decided again from 10
        assertEquals(1, t.accounts.conflicts());
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void three_payouts_of_20_from_50_two_are_held() {
        TransferId q1 = TransferId.newId(), q2 = TransferId.newId();
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(q1, t.payout(a.m, "20.00"))));
        reserved(reserve(q2, t.payout(a.m, "20.00")));  // conflicted once, 30 left, fits
        refused(reserve(TransferId.newId(), t.payout(a.m, "20.00")));
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    // ---- stopped between steps (Confirmation 2, 3) ----

    @Test
    void stopped_after_reserve_nothing_is_lost() {
        reserved(reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(usdc("50.00"), t.balance(a.m));
        assertEquals(usdc("10.00"), t.available(a.m));
        assertEquals(usdc("50.00"), t.balance(a.custody));
    }

    @Test
    void stopped_after_post_the_hold_is_not_counted_twice() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        reserved(reserve(p, payout));
        ledger.post(p, payout);
        assertEquals(usdc("10.00"), t.balance(a.m));
        assertEquals(usdc("10.00"), t.available(a.m));
        assertEquals(usdc("10.00"), t.balance(a.custody));
    }

    @Test
    void release_twice_and_post_twice_change_nothing() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        reserved(reserve(p, payout));
        Transfer first = ledger.post(p, payout);
        ledger.release(p);
        ledger.release(p);
        assertSame(first, ledger.post(p, payout), "a retried post returns what was posted");
        assertEquals(usdc("10.00"), t.balance(a.m));
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void a_cancelled_payout_gets_its_money_back_on_release() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        reserved(reserve(p, payout));
        ledger.release(p);
        assertEquals(usdc("50.00"), t.available(a.m));
        assertThrows(IllegalStateException.class, () -> ledger.post(p, payout), "its hold is gone");
    }

    // ---- what the guard checks ----

    @Test
    void the_fee_on_top_is_part_of_the_check() {
        refused(reserve(TransferId.newId(), t.payout(a.m, "49.80", "0.50")));
        ledger.run(TransferId.newId(), t.payout(a.m, "49.50", "0.50"));
        assertEquals(usdc("0"), t.balance(a.m));
    }

    @Test
    void a_monthly_fee_m_cant_pay_is_refused_and_holds_nothing() {
        refused(reserve(TransferId.newId(), new MonthlyFee(a.m, a.fees, usdc("60.00"))));
        assertEquals(usdc("50.00"), t.available(a.m));
        assertTrue(t.accounts.activeHolds(a.m.id()).isEmpty());
    }

    @Test
    void a_transfer_holds_on_the_sender_only() {
        TransferId x = TransferId.newId();
        Posting toN = new MerchantTransfer(a.m, a.n, usdc("30.00"));
        reserved(reserve(x, toN));
        assertEquals(usdc("20.00"), t.available(a.m));
        assertEquals(usdc("0"), t.available(a.n), "N can't spend money that isn't posted");
        ledger.post(x, toN);
        ledger.release(x);
        assertEquals(usdc("20.00"), t.balance(a.m));
        assertEquals(usdc("30.00"), t.available(a.n));
    }

    @Test
    void the_same_unidentified_money_assigned_twice_only_one_is_held() {
        // T1 event 6 (16 Dec): without a guard, unidentified goes to -12.00
        ledger.run(TransferId.newId(), new UnidentifiedDeposit(a.custody, a.unidentified, usdc("12.00"), "0xc1"));
        t.accounts.beforeNextCheckedSave(() ->
            reserved(reserve(TransferId.newId(), new UnidentifiedAssignment(a.unidentified, a.n, usdc("12.00")))));
        refused(reserve(TransferId.newId(), new UnidentifiedAssignment(a.unidentified, a.m, usdc("12.00"))));
        assertEquals(usdc("0"), t.available(a.unidentified));
    }

    // ---- what may land between load and save (23 Dec: why reading is safe) ----

    @Test
    void a_payout_of_another_merchant_causes_no_conflict() {
        t.deposit(a.n, "50.00", "0xb1");
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(TransferId.newId(), t.payout(a.n, "40.00"))));
        reserved(reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(0, t.accounts.conflicts(), "M and N share only custody, and nothing checks custody");
    }

    @Test
    void a_deposit_landing_before_the_save_causes_no_conflict() {
        t.accounts.beforeNextCheckedSave(() -> t.deposit(a.m, "10.00", "0xa2"));
        reserved(reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(0, t.accounts.conflicts(), "a deposit only raises available (T5 decision)");
        assertEquals(usdc("20.00"), t.available(a.m));
    }

    @Test
    void a_post_landing_before_the_save_causes_no_conflict() {
        t.deposit(a.m, "50.00", "0xa2");   // M has 100
        TransferId p1 = TransferId.newId();
        Posting payout1 = t.payout(a.m, "40.00");
        reserved(reserve(p1, payout1));
        t.accounts.beforeNextCheckedSave(() -> ledger.post(p1, payout1));
        reserved(reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(0, t.accounts.conflicts(), "the post swaps P1's hold for its entries: available unchanged");
        assertEquals(usdc("20.00"), t.available(a.m));
    }

    @Test
    void a_reorg_landing_before_the_save_makes_it_decide_again() {
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG))));
        refused(reserve(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(1, t.accounts.conflicts(), "the reorg's hold bumped M's version");
        assertEquals(usdc("0"), t.available(a.m));
    }

    // ---- facts ----

    @Test
    void a_facts_hold_changes_the_version_without_checking_it() {
        long before = t.accounts.version(a.m.id());
        reserved(reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertEquals(before + 1, t.accounts.version(a.m.id()));
        assertEquals(0, t.accounts.conflicts());
    }

    @Test
    void a_fact_never_conflicts() {
        // 25 Dec, Q3: a fact decides nothing, so it changes the version without checking it.
        // The competing write would run before a checked save; a fact's save isn't checked.
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(TransferId.newId(), t.payout(a.m, "40.00"))));
        reserved(reserve(TransferId.newId(), new Reversal(d1, ReversalReason.REORG)));
        assertEquals(0, t.accounts.conflicts());
    }

    @Test
    void a_fact_is_never_refused_even_below_0() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        reserved(reserve(p, payout));
        TransferId r = TransferId.newId();
        Posting reorg = new Reversal(d1, ReversalReason.REORG);
        reserved(reserve(r, reorg));                     // 10 available, 50 held for the fact
        assertEquals(usdc("-40.00"), t.available(a.m));
        ledger.post(r, reorg);
        ledger.release(r);
        ledger.post(p, payout);
        ledger.release(p);
        assertEquals(usdc("-40.00"), t.balance(a.m), "50 in, 40 out, then the 50 was reorged away");
        assertEquals(usdc("-40.00"), t.available(a.m));
    }

    @Test
    void two_reorgs_of_the_same_deposit_only_one_posts() {
        // T5 (18-21 Dec): reversed at most once, by the unique link
        Posting reorg = new Reversal(d1, ReversalReason.REORG);
        TransferId r1 = TransferId.newId(), r2 = TransferId.newId();
        reserved(reserve(r1, reorg));
        reserved(reserve(r2, reorg));
        ledger.post(r1, reorg);
        ledger.release(r1);
        assertThrows(IllegalStateException.class, () -> ledger.post(r2, reorg));
        ledger.release(r2);
        assertEquals(usdc("0"), t.balance(a.m));
        assertEquals(usdc("0"), t.available(a.m));
    }

    // ---- no way around the guard ----

    @Test
    void a_decision_cant_be_posted_without_its_hold() {
        assertThrows(IllegalStateException.class, () -> ledger.post(TransferId.newId(), t.payout(a.m, "40.00")));
        assertEquals(usdc("50.00"), t.balance(a.m));
    }

    @Test
    void a_decision_cant_be_posted_for_more_than_its_hold() {
        TransferId p = TransferId.newId();
        reserved(reserve(p, t.payout(a.m, "10.00")));
        assertThrows(IllegalStateException.class, () -> ledger.post(p, t.payout(a.m, "40.00")));
        assertEquals(usdc("50.00"), t.balance(a.m));
    }

    @Test
    void a_deposit_has_nothing_to_reserve() {
        assertThrows(IllegalArgumentException.class, () -> reserve(TransferId.newId(),
            new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("0"), "0xa9")));
    }

    // ---- the same request twice (25 Dec: idempotent) ----

    @Test
    void reserving_the_same_request_twice_gives_back_the_same_hold() {
        TransferId p = TransferId.newId();
        Hold first = reserved(reserve(p, t.payout(a.m, "40.00"))).hold();
        Hold again = reserved(reserve(p, t.payout(a.m, "40.00"))).hold();
        assertEquals(first, again);
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void the_same_request_racing_itself_gives_back_the_same_hold() {
        TransferId p = TransferId.newId();
        Posting payout = t.payout(a.m, "40.00");
        t.accounts.beforeNextCheckedSave(() -> reserved(reserve(p, payout)));
        Hold hold = reserved(reserve(p, payout)).hold();   // conflicted, decided again, found its own hold
        assertEquals(Hold.active(p, a.m.id(), usdc("40.00")), hold);
        assertEquals(1, t.accounts.activeHolds(a.m.id()).size());
        assertEquals(1, t.accounts.conflicts());
        assertEquals(usdc("10.00"), t.available(a.m));
    }

    @Test
    void the_same_transfer_id_for_another_amount_is_refused() {
        TransferId p = TransferId.newId();
        reserved(reserve(p, t.payout(a.m, "40.00")));
        refused(reserve(p, t.payout(a.m, "30.00")));
        assertEquals(usdc("10.00"), t.available(a.m));
    }
}
