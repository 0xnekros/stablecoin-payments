package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.runRetrying;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T8, given: the merchant guard, reserve -> post -> release (ADR 2, 18 Dec).
 * A race here = two loads, then two saves, in one thread.
 * Re-running the setup script rewrites this file.
 *
 * Words used below:
 *   balance    sum of M's posted entries
 *   available  balance minus the holds that still count
 *   conflict   save() throws StaleVersion: the decision read something that changed. Decide again.
 *   refusal    decide() returns Refused: not enough money, or the status says no.
 */
class MerchantGuardTest {

    final Dm2Support s = new Dm2Support();
    Transfer depositM;

    MerchantGuardTest() {
        depositM = run(s, s.deposit("M", usdc("50.00"), usdc("0"), "0xa1"));
    }

    // ---- ADR 2 Confirmation, line 1 ----

    @Test
    void two_payouts_decided_from_the_same_old_balance_exactly_one_passes() {
        Dm2.Decision d1 = s.decide(s.payout("M", usdc("40.00"), usdc("0")));
        Dm2.Decision d2 = s.decide(s.payout("M", usdc("40.00"), usdc("0")));
        staged(d1);
        assertInstanceOf(Dm2.Staged.class, d2, "the second decision was refused before the first was saved: "
            + "do both loads share one object? Each load must be a copy");

        s.save(staged(d1));
        assertThrows(Dm2.StaleVersion.class, () -> s.save(staged(d2)), "both decided from 50.00: the second save must conflict");

        refused(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));   // decided again: a refusal now
        assertEquals(usdc("50.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
    }

    // ---- ADR 2 Confirmation, lines 2 and 3: stopped between steps ----

    @Test
    void stopped_after_reserve_nothing_is_lost() {
        s.save(staged(s.decide(s.payout("M", usdc("40.00"), usdc("0")))));
        assertEquals(usdc("50.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
        assertEquals(usdc("50.00"), s.balance("custody"));
    }

    @Test
    void stopped_after_post_the_hold_is_not_subtracted_twice() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.post(p);
        assertEquals(usdc("10.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
        assertEquals(usdc("10.00"), s.balance("custody"));
    }

    @Test
    void release_twice_changes_nothing_and_post_twice_is_refused() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.post(p);
        s.release(p);
        s.release(p);
        assertThrows(RuntimeException.class, () -> s.post(p), "the same transfer id posted twice");
        assertEquals(usdc("10.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
    }

    // ---- what the guard checks ----

    @Test
    void the_fee_on_top_is_part_of_the_check() {
        refused(s.decide(s.payout("M", usdc("49.80"), usdc("0.50"))));
        run(s, s.payout("M", usdc("49.50"), usdc("0.50")));
        assertEquals(usdc("0"), s.balance("M"));
    }

    @Test
    void a_monthly_fee_m_cant_pay_is_refused_and_changes_nothing() {
        refused(s.decide(s.monthlyFee("M", usdc("60.00"))));
        assertEquals(usdc("50.00"), s.available("M"));
        assertEquals(usdc("0"), s.balance("fees"));
    }

    @Test
    void a_transfer_holds_on_the_sender_only() {
        Dm2.Staged t = staged(s.decide(s.transfer("M", "N", usdc("30.00"))));
        s.save(t);
        assertEquals(usdc("20.00"), s.available("M"));
        assertEquals(usdc("0"), s.available("N"), "N can't spend money that isn't posted yet");
        s.post(t);
        s.release(t);
        assertEquals(usdc("20.00"), s.balance("M"));
        assertEquals(usdc("30.00"), s.balance("N"));
        assertEquals(usdc("30.00"), s.available("N"));
    }

    @Test
    void the_same_unidentified_money_assigned_twice_exactly_one_passes() {
        // T1 event 6 (16 Dec): without a guard, unidentified goes to -12.00 and the gap doesn't move
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xa3"));
        Dm2.Staged a1 = staged(s.decide(s.assignUnidentified("N", usdc("12.00"))));
        Dm2.Staged a2 = staged(s.decide(s.assignUnidentified("M", usdc("12.00"))));
        s.save(a1);
        assertThrows(Dm2.StaleVersion.class, () -> s.save(a2));
        refused(s.decide(s.assignUnidentified("M", usdc("12.00"))));
    }

    // ---- no false conflicts ----

    @Test
    void payouts_of_different_merchants_do_not_conflict() {
        run(s, s.deposit("N", usdc("50.00"), usdc("0"), "0xb1"));
        Dm2.Staged pm = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        Dm2.Staged pn = staged(s.decide(s.payout("N", usdc("40.00"), usdc("0"))));
        s.save(pm);
        assertDoesNotThrow(() -> s.save(pn), "M and N share only custody, and nothing checks custody (ADR 2)");
    }

    @Test
    void a_deposit_does_not_make_a_payout_conflict() {
        // T5 (18-21 Dec): deposits never read or change M's version. A deposit the decision missed
        // only makes it too careful. Delete this test if you change that decision, and say why.
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        run(s, s.deposit("M", usdc("10.00"), usdc("0"), "0xa2"));
        assertDoesNotThrow(() -> s.save(p));
    }

    // ---- facts lower M too ----

    @Test
    void a_fact_posted_after_a_payout_was_decided_makes_that_decision_stale() {
        // the rule from 18 Dec: a write must change the version if it can turn a guarded decision into a wrong yes
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        run(s, s.reversal(depositM, Dm2.Reason.REORG));
        assertThrows(Dm2.StaleVersion.class, () -> s.save(p), "decided from 50.00, but the 50.00 is gone");
        refused(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        assertEquals(usdc("0"), s.balance("M"));
    }

    @Test
    void a_fact_is_never_refused_and_ends_up_posted_even_below_0() {
        Object reorg = s.reversal(depositM, Dm2.Reason.REORG);
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        Dm2.Staged r = staged(s.decide(reorg));   // a fact gets a yes, whatever the balance
        s.save(p);                                // the payout's hold lands first
        try {
            s.save(r);
        } catch (Dm2.StaleVersion conflict) {     // if your facts check what they loaded: decide again
            r = staged(s.decide(reorg));
            s.save(r);
        }
        s.post(r);
        s.release(r);
        s.post(p);
        s.release(p);
        assertEquals(usdc("-40.00"), s.balance("M"), "50 in, 40 out, then the 50 was reorged away");
        assertEquals(usdc("-40.00"), s.available("M"));
    }

    @Test
    void two_reorgs_of_the_same_deposit_race_and_only_one_posts() {
        // T5 (18-21 Dec): reversed at most once. Both decided before either posted, as in the
        // run where both agents saw 0 reversals and M ended at -30.00.
        Object reorg = s.reversal(depositM, Dm2.Reason.REORG);
        Dm2.Staged r1 = staged(s.decide(reorg));
        Dm2.Staged r2 = staged(s.decide(reorg));
        s.save(r1);
        s.post(r1);
        s.release(r1);
        try {
            s.save(r2);
            s.post(r2);
            fail("the same deposit was reversed twice");
        } catch (Dm2.StaleVersion conflict) {
            Dm2.Decision again = s.decide(reorg);
            if (again instanceof Dm2.Staged st) {
                assertThrows(RuntimeException.class, () -> {
                    s.save(st);
                    s.post(st);
                }, "the same deposit was reversed twice");
            }
        } catch (RuntimeException refusedByTheLog) {
            // e.g. a duplicate key on the link to the original
        }
        assertEquals(usdc("0"), s.balance("M"));
        assertEquals(usdc("0"), s.balance("custody"));
    }
}
