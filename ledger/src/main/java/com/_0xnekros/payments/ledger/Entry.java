package com._0xnekros.payments.ledger;

import java.util.Objects;

/*
 * Identity is NOT decided here on purpose. Two identical 10.00 debits are two events, so an
 * Entry is an entity, but which identity it gets (a global EntryId, transfer + line number,
 * or none, with reversals pointing at the whole transfer) is your ADR 12 decision.
 * The tests only use debit(...) and credit(...), so you can change the fields later.
 *
 */
public record Entry(AccountId account, Direction direction, Money amount) {

    public Entry {
        Objects.requireNonNull(account, "Account must not be null");
        Objects.requireNonNull(direction, "Direction must not be null");
        Objects.requireNonNull(amount, "Amount must not be null");

        if (!amount.isPositive()) {
            throw new IllegalArgumentException("Amount must be positive, got " + amount);
        }
    }

    public static Entry debit(AccountId account, Money amount) {
        return new Entry(account, Direction.DEBIT, amount);
    }

    public static Entry credit(AccountId account, Money amount) {
        return new Entry(account, Direction.CREDIT, amount);
    }
}
