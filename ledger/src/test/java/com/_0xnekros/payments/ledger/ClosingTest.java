package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T8, given: closing, as designed in T5 (18-21 Dec).
 *   OPEN -> CLOSING   no conditions; changes the version, so decisions loaded before it go stale
 *   CLOSING           allows one decision: paying out the rest
 *   CLOSING -> CLOSED only with balance 0 and no hold that still counts
 *   deposits          never read the status: one can arrive after CLOSED (T10 finds it)
 * Re-running the setup script rewrites this file.
 */
class ClosingTest {

    final Dm2Support s = new Dm2Support();

    ClosingTest() {
        run(s, s.deposit("M", usdc("50.00"), usdc("0"), "0xa1"));
    }

    @Test
    void closing_refuses_new_decisions_but_pays_out_the_rest() {
        s.startClosing("M");
        assertEquals("CLOSING", s.status("M"));
        refused(s.decide(s.transfer("M", "N", usdc("10.00"))));
        refused(s.decide(s.payout("M", usdc("10.00"), usdc("0"))));   // not the rest
        run(s, s.payout("M", usdc("49.50"), usdc("0.50")));            // the rest, fee included
        s.finishClosing("M");
        assertEquals("CLOSED", s.status("M"));
    }

    @Test
    void start_closing_makes_an_older_decision_stale() {
        Dm2.Staged p = staged(s.decide(s.transfer("M", "N", usdc("10.00"))));
        s.startClosing("M");
        assertThrows(Dm2.StaleVersion.class, () -> s.save(p));
        refused(s.decide(s.transfer("M", "N", usdc("10.00"))));
    }

    @Test
    void closing_waits_for_holds_and_for_balance_0() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.startClosing("M");
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "a hold still counts");
        s.post(p);
        s.release(p);
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "balance is 10.00");
        run(s, s.payout("M", usdc("10.00"), usdc("0")));
        s.finishClosing("M");
        assertEquals("CLOSED", s.status("M"));
    }

    @Test
    void only_a_closing_account_can_be_closed() {
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "OPEN -> CLOSED skips CLOSING");
        assertEquals("OPEN", s.status("M"));
    }

    @Test
    void a_deposit_after_closed_still_posts() {
        s.startClosing("M");
        run(s, s.payout("M", usdc("50.00"), usdc("0")));
        s.finishClosing("M");
        run(s, s.deposit("M", usdc("20.00"), usdc("0"), "0xa2"));
        assertEquals(usdc("20.00"), s.balance("M"));
        assertEquals("CLOSED", s.status("M"));
    }
}
