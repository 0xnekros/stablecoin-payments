package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;

/** A Ledger over fresh in-memory stores, with every TestAccounts account opened. One per test. */
final class TestLedger {

    final TestAccounts a = new TestAccounts();
    final InMemoryAccounts accounts = new InMemoryAccounts();
    final InMemoryTransfers transfers = new InMemoryTransfers();
    final Ledger ledger = new Ledger(accounts, transfers);

    TestLedger() {
        a.all().forEach(ledger::open);
    }

    Transfer deposit(Account merchant, String gross, String txHash) {
        return ledger.run(TransferId.newId(), new Deposit(a.custody, merchant, a.fees, usdc(gross), usdc("0"), txHash));
    }

    Posting payout(Account merchant, String amount, String fee) {
        return new Payout(merchant, a.custody, a.fees, usdc(amount), usdc(fee));
    }

    Posting payout(Account merchant, String amount) {
        return payout(merchant, amount, "0");
    }

    Money balance(Account account) {
        return ledger.balance(account.id());
    }

    Money available(Account account) {
        return ledger.available(account.id());
    }
}
