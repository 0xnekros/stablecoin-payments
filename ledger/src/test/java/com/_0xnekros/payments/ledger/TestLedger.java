package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A Ledger over fresh in-memory stores, with every TestAccounts account opened, and company money
 * opened for USDC and EURC. One per test.
 */
final class TestLedger {

    final TestAccounts a = new TestAccounts();
    final InMemoryAccounts accounts = new InMemoryAccounts();
    final InMemoryTransfers transfers = new InMemoryTransfers();
    final InMemoryTreasury treasury = new InMemoryTreasury();
    final Ledger ledger = new Ledger(accounts, transfers, treasury);

    TestLedger() {
        a.all().forEach(ledger::open);
        treasury.open(new CompanyMoney(Currency.USDC));
        treasury.open(new CompanyMoney(Currency.EURC));
    }

    // ---- postings, fees 0 unless given ----

    Transfer deposit(Account merchant, String gross, String txHash) {
        return run(new Deposit(a.custody, merchant, a.fees, usdc(gross), usdc("0"), txHash));
    }

    Posting payout(Account merchant, String amount, String fee) {
        return new Payout(merchant, a.custody, a.fees, usdc(amount), usdc(fee));
    }

    Posting payout(Account merchant, String amount) {
        return payout(merchant, amount, "0");
    }

    Posting topUp(String amount) {
        return new CustodyTopUp(a.custody, a.companyWallet, usdc(amount));
    }

    Posting withdrawal(String amount) {
        return new FeeWithdrawal(a.companyWallet, a.custody, usdc(amount));
    }

    Posting credit(Account merchant, String amount) {
        return new MerchantCredit(merchant, a.creditsExpense, usdc(amount));
    }

    Posting cover(Account merchant, String amount) {
        return new DebtCover(merchant, a.creditsExpense, usdc(amount));
    }

    Posting transfer(Account from, Account to, String amount) {
        return new MerchantTransfer(from, to, usdc(amount));
    }

    static Posting reorg(Transfer original) {
        return new Reversal(original, ReversalReason.REORG);
    }

    static Posting mistake(Transfer original) {
        return new Reversal(original, ReversalReason.MISTAKE);
    }

    Transfer run(Posting posting) {
        return ledger.run(TransferId.newId(), posting);
    }

    // ---- starting balances: custody, (K,) N, M ----

    /** Custody 80, N 30, M −60: company money 50. Returns the top-up of 110. */
    Transfer start80_30_minus60() {
        Transfer topUp = run(topUp("110"));
        deposit(a.n, "30", "0xn1");
        Transfer h1 = deposit(a.m, "60", "0xh1");
        run(payout(a.m, "60"));
        run(reorg(h1));
        return topUp;
    }

    /** Custody 140, N 30, M 0: company money 110. Returns M's deposit of 60, already paid out. */
    Transfer start140_30_0() {
        run(topUp("110"));
        deposit(a.n, "30", "0xn1");
        Transfer h1 = deposit(a.m, "60", "0xh1");
        run(payout(a.m, "60"));
        return h1;
    }

    /** Custody 100, N 50, M 30: company money 20. */
    void start100_50_30() {
        run(topUp("20"));
        deposit(a.n, "50", "0xn1");
        deposit(a.m, "30", "0xm1");
    }

    /** Custody 100, N 30, M 0: company money 70. */
    void start100_30_0() {
        run(topUp("70"));
        deposit(a.n, "30", "0xn1");
    }

    /** Custody 150, N 80, M 50: company money 20. Returns M's deposit of 50. */
    Transfer start150_80_50() {
        run(topUp("20"));
        deposit(a.n, "80", "0xn1");
        return deposit(a.m, "50", "0xh2");
    }

    /** Custody 200, K 120, N 30, M −60: company money 50. */
    void start200_120_30_minus60() {
        run(topUp("110"));
        deposit(a.k, "120", "0xk1");
        deposit(a.n, "30", "0xn1");
        Transfer h1 = deposit(a.m, "60", "0xh1");
        run(payout(a.m, "60"));
        run(reorg(h1));
    }

    /** Custody 50, N 0, M 0: company money 50. Returns the transfer M→N 30, whose money N paid out. */
    Transfer start50_0_0() {
        run(topUp("50"));
        deposit(a.m, "30", "0xm1");
        Transfer t9 = run(transfer(a.m, a.n, "30"));
        run(payout(a.n, "30"));
        return t9;
    }

    /**
     * Custody 80, N 30, M −60, as start80_30_minus60, but M also had a deposit of 70 that it paid out.
     * Returns that deposit: a reorg can still take it away.
     */
    Transfer start80_30_minus60_with_another_deposit_of_70() {
        run(topUp("110"));
        deposit(a.n, "30", "0xn1");
        Transfer h1 = deposit(a.m, "60", "0xh1");
        Transfer h3 = deposit(a.m, "70", "0xh3");
        run(payout(a.m, "130"));
        run(reorg(h1));
        return h3;
    }

    // ---- reads ----

    Money balance(Account account) {
        return ledger.balance(account.id());
    }

    Money available(Account account) {
        return ledger.available(account.id());
    }

    Money companyMoney() {
        return ledger.companyMoney(Currency.USDC);
    }

    Money companyAvailable() {
        return ledger.companyAvailable(Currency.USDC);
    }

    long treasuryVersion() {
        return treasury.version(Currency.USDC);
    }

    /** The posted balances, and the company money they add up to. */
    void assertBooks(String custody, String n, String m, String companyMoney) {
        assertEquals(usdc(custody), balance(a.custody), "custody");
        assertEquals(usdc(n), balance(a.n), "N");
        assertEquals(usdc(m), balance(a.m), "M");
        assertEquals(usdc(companyMoney), companyMoney(), "company money");
    }
}
