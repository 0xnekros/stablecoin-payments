package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T9, given: the company-money guard.
 *   company money = custody minus what we owe (M, N, unidentified). Must not go below 0.
 *   15 Dec: postings that lower it need a guard (fee withdrawal, merchant credit, ...).
 *   17 Dec: once facts can push a merchant below 0, a negative merchant counts as 0 here,
 *           or we spend money N is owed.
 *   ADR 2:  its own record with a version and no stored amount.
 * Re-running the setup script rewrites this file.
 */
class CompanyMoneyTest {

    final Dm2Support s = new Dm2Support();

    @Test
    void company_money_is_custody_minus_what_we_owe() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        assertEquals(usdc("1.50"), s.companyMoney());
        run(s, s.ownMoneyIn(usdc("10.00")));
        assertEquals(usdc("11.50"), s.companyMoney());
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xc1"));
        assertEquals(usdc("11.50"), s.companyMoney(), "unidentified money is owed too");
    }

    @Test
    void two_spends_that_together_exceed_company_money_exactly_one_passes() {
        // T1 Q1 (16 Dec): they share no account, but both spend company money
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        Dm2.Staged c = staged(s.decide(s.merchantCredit("N", usdc("1.00"))));
        s.save(w);
        assertThrows(Dm2.StaleVersion.class, () -> s.save(c));
        refused(s.decide(s.merchantCredit("N", usdc("1.00"))));
        s.post(w);
        s.release(w);
        assertEquals(usdc("0.50"), s.companyMoney());
    }

    @Test
    void spending_exactly_all_of_it_passes() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.feeWithdrawal(usdc("1.00")));
        assertEquals(usdc("0"), s.companyMoney());
        refused(s.decide(s.feeWithdrawal(usdc("0.000001"))));
    }

    @Test
    void a_payout_does_not_make_a_withdrawal_conflict() {
        // ADR 2: only postings that lower company money touch its record. A payout raises it by the fee.
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        run(s, s.payout("M", usdc("10.00"), usdc("0.10")));
        assertDoesNotThrow(() -> s.save(w));
    }

    @Test
    void a_reorg_lowers_company_money_and_makes_an_older_spend_stale() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.50"))));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        assertEquals(usdc("0.50"), s.companyMoney());
        assertThrows(Dm2.StaleVersion.class, () -> s.save(w));
        refused(s.decide(s.feeWithdrawal(usdc("1.50"))));
    }

    @Test
    void a_negative_merchant_counts_as_0() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("200.00"), usdc("0"), "0xb1"));
        run(s, s.payout("M", usdc("60.00"), usdc("0")));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        run(s, s.ownMoneyIn(usdc("5.00")));
        // custody 145.00 | M -60.00 | N 200.00
        // counting M as -60.00, the gap is 5.00 and a 1.00 withdrawal would pass: paid with N's money
        assertEquals(usdc("-60.00"), s.balance("M"));
        assertEquals(usdc("-55.00"), s.companyMoney());
        refused(s.decide(s.feeWithdrawal(usdc("1.00"))));
    }

    @Test
    void covering_a_debt_books_the_loss_but_spends_nothing_more() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("200.00"), usdc("0"), "0xb1"));
        run(s, s.payout("M", usdc("60.00"), usdc("0")));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        run(s, s.ownMoneyIn(usdc("61.00")));
        // custody 201.00 | M -60.00 | N 200.00
        assertEquals(usdc("1.00"), s.companyMoney());
        run(s, s.coverDebt("M", usdc("60.00")));
        assertEquals(usdc("0"), s.balance("M"));
        assertEquals(usdc("1.00"), s.companyMoney());
        refused(s.decide(s.coverDebt("M", usdc("1.01"))));   // M is at 0 now: all of it would be company money
    }

    @Test
    void a_correction_that_pushes_a_merchant_below_0_makes_an_older_spend_stale() {
        // the plain gap doesn't move here; company money does
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Transfer mToN = run(s, s.transfer("M", "N", usdc("30.00")));
        run(s, s.payout("N", usdc("79.50"), usdc("0")));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        run(s, s.reversal(mToN, Dm2.Reason.MISTAKE));
        // custody 70.50 | M 99.00 | N -30.00
        assertEquals(usdc("-28.50"), s.companyMoney());
        assertThrows(Dm2.StaleVersion.class, () -> s.save(w));
        refused(s.decide(s.feeWithdrawal(usdc("1.00"))));
    }
}
