package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.run;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * DM2-lab T10, given: detecting checks. They run over everything posted and prevent nothing.
 * Codes, from T2 (16 Dec) and T5 (18-21 Dec):
 *   A               an account we owe (M, N, unidentified) is below 0
 *   B               company money is below 0
 *   C               a transfer lowers company money, but its group isn't guarded
 *   F               a deposit changes company money by something other than its agreed fee
 *   CLOSED_NONZERO  a CLOSED account holds money
 * C and F have no given test: you make them fire by breaking your own code (workbook, T10).
 * Re-running the setup script rewrites this file.
 */
class DetectingChecksTest {

    final Dm2Support s = new Dm2Support();

    DetectingChecksTest() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
    }

    @Test
    void a_normal_day_finds_nothing() {
        run(s, s.payout("M", usdc("30.00"), usdc("0.30")));
        run(s, s.transfer("N", "M", usdc("20.00")));
        run(s, s.monthlyFee("M", usdc("5.00")));
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xc1"));
        run(s, s.assignUnidentified("N", usdc("12.00")));
        run(s, s.feeWithdrawal(usdc("2.00")));
        run(s, s.merchantCredit("N", usdc("3.00")));
        run(s, s.ownMoneyIn(usdc("10.00")));
        assertEquals(Set.of(), s.findings());
    }

    @Test
    void a_payout_past_the_balance_is_found() {
        s.postUnguarded(s.payout("M", usdc("120.00"), usdc("0")));
        assertTrue(s.findings().contains("A"), "M is at -21.00: " + s.findings());
    }

    @Test
    void spending_more_company_money_than_we_have_is_found() {
        s.postUnguarded(s.feeWithdrawal(usdc("5.00")));
        assertTrue(s.findings().contains("B"), "company money is -3.50: " + s.findings());
        assertFalse(s.findings().contains("A"), "no merchant is below 0");
    }

    @Test
    void a_reorg_below_0_posts_and_is_found() {
        // T3 rule, line 3 (17 Dec): a fact always goes through, even below 0, and raises an alert
        Transfer dep = run(s, s.deposit("M", usdc("10.00"), usdc("0"), "0xa2"));
        run(s, s.payout("M", usdc("109.00"), usdc("0")));
        run(s, s.reversal(dep, Dm2.Reason.REORG));
        assertEquals(usdc("-10.00"), s.balance("M"));
        assertTrue(s.findings().contains("A"), s.findings().toString());
    }

    @Test
    void money_in_a_closed_account_is_found() {
        s.startClosing("M");
        run(s, s.payout("M", usdc("99.00"), usdc("0")));
        s.finishClosing("M");
        assertEquals(Set.of(), s.findings());
        run(s, s.deposit("M", usdc("20.00"), usdc("0.20"), "0xa3"));
        assertTrue(s.findings().contains("CLOSED_NONZERO"), s.findings().toString());
    }

    @Test
    void an_unguarded_merchant_credit_past_company_money_is_found() {
        s.postUnguarded(s.merchantCredit("N", usdc("2.00")));
        assertTrue(s.findings().contains("B"), "company money is -0.50: " + s.findings());
    }
}
