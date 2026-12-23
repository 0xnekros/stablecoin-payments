package com._0xnekros.payments.ledger;

import java.util.Objects;

/**
 * One flow, one event. Each record carries the accounts and amounts it needs, checks its own
 * roles and currency in its constructor, and turns itself into a Transfer through toTransfer.
 */
sealed interface Posting
    permits Deposit, UnidentifiedDeposit, CustodyTopUp, Payout, MerchantTransfer,
    MonthlyFee, UnidentifiedAssignment, FeeWithdrawal, MerchantCredit,
    DebtCover, Reversal {

    Transfer toTransfer(TransferId id);

    static void requirePurpose(Account account, AccountPurpose expected) {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(expected, "expected purpose");
        if (account.purpose() != expected) {
            throw new IllegalArgumentException(
                "Account purpose is wrong: expected " + expected + ", got " + account.purpose());
        }
    }

    static void requireCurrency(Money money, Account... accounts) {
        Objects.requireNonNull(money, "money");
        Objects.requireNonNull(accounts, "accounts");
        for (Account account : accounts) {
            Objects.requireNonNull(account, "account");
            if (account.currency() != money.currency()) {
                throw new IllegalArgumentException(
                    "currency mismatch for account id " + account.id() + ": " + account.currency() + " vs " + money.currency());
            }
        }
    }

    static void requirePositive(Money money, String name) {
        Objects.requireNonNull(money, name);
        if (!money.isPositive()) {
            throw new IllegalArgumentException(name + " must be positive, got " + money);
        }
    }
}
