package com._0xnekros.payments.ledger;

import java.util.Objects;

/*
 * TODO(T4): the Account aggregate. An entity WITHOUT a balance and WITHOUT entries.
 *
 * Fields: AccountId id, Currency currency, AccountPurpose purpose, AccountStatus status.
 * No balance field: whether Account gets one is decided in DM2. No list of entries: an
 * account's entries grow without limit (DM1.4), and entries live inside Transfer.
 *
 * Build:
 *   - static open(AccountId, Currency, AccountPurpose): status OPEN; nulls -> NullPointerException
 *   - close(): OPEN -> CLOSED; closing a CLOSED account -> IllegalStateException.
 *     Use AccountStatus.canMoveTo for the decision
 *   - equals/hashCode by id only (an entity: same id = same account, whatever its status)
 *   - getters id(), currency(), purpose(), status()
 *
 * Check: ./gradlew :ledger:test --tests '*AccountTest'
 */
public final class Account {

    private final AccountId id;
    private final Currency currency;
    private final AccountPurpose purpose;
    private AccountStatus status;

    private Account(final AccountId id, final Currency currency, final AccountPurpose purpose, final AccountStatus status) {
        this.id = Objects.requireNonNull(id, "id");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        this.status = Objects.requireNonNull(status, "status");
    }

    public static Account open(AccountId id, Currency currency, AccountPurpose purpose) {
        return new Account(id, currency, purpose, AccountStatus.OPEN);
    }

    void close() {
        if (!status.canMoveTo(AccountStatus.CLOSED)) {
            throw new IllegalStateException(
                    "Account status can't move from " + status.name() + " to " + AccountStatus.CLOSED.name()
            );
        }
        this.status = AccountStatus.CLOSED;
    }

    public AccountId id() {
        return id;
    }

    public Currency currency() {
        return currency;
    }

    public AccountPurpose purpose() {
        return purpose;
    }

    public AccountStatus status() {
        return status;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Account && id.equals(((Account) obj).id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
