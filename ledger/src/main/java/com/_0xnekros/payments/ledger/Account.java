package com._0xnekros.payments.ledger;

import java.util.Objects;
import java.util.Optional;

/*
 *
 * Fields: AccountId id, Currency currency, AccountPurpose purpose, AccountStatus status.
 * No balance field: whether Account gets one is decided in DM2. No list of entries: an
 * account's entries grow without limit (DM1.4), and entries live inside Transfer.
 *
 * Build:
 *   - static open(AccountId, Currency, AccountPurpose): status OPEN; nulls -> NullPointerException
 *   - startClosing(): OPEN -> CLOSING; finishClosing(balance, holdsCounting): CLOSING -> CLOSED,
 *     only with both at 0. Any other move -> IllegalStateException.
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

    static Account restore(
        AccountId id,
        Currency currency,
        AccountPurpose purpose,
        AccountStatus status
    ) {
        return new Account(id, currency, purpose, status);
    }

    /** What this transfer takes from the account, if it is one we owe. Empty: no hold needed. */
    Optional<Money> amountToHold(Transfer transfer) {
        Objects.requireNonNull(transfer, "transfer");
        if (!purpose.isOwed()) {
            return Optional.empty();
        }
        return transfer.entries().stream()
            .filter(entry -> entry.account().equals(id))
            .filter(entry -> entry.direction() == Direction.DEBIT)
            .map(Entry::amount)
            .reduce(Money::plus);
    }

    Reservation reserve(
        TransferId transferId,
        TransferType transferType,
        Money amount,
        Money available
    ) {
        Objects.requireNonNull(transferId, "transferId");
        Objects.requireNonNull(transferType, "transferType");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(available, "available");
        Posting.requireCurrency(amount, this);
        Posting.requireCurrency(available, this);

        // No default in either switch: a new group or status must fail the build, not get a hold.
        return switch (transferType.group()) {
            case RAISE -> throw new IllegalArgumentException(
                "Nothing to reserve for a raise, transferType: " + transferType.value()
            );
            case FACT, CORRECTION -> hold(transferId, amount);
            case DECISION -> switch (status) {
                case OPEN -> holdIfCovered(transferId, amount, available);
                case CLOSING -> transferType == TransferType.PAYOUT
                    ? holdIfCovered(transferId, amount, available)
                    : new Reservation.Refused(
                        "A closing account only allows payouts, transferType: " + transferType.value()
                    );
                case CLOSED -> new Reservation.Refused("Can't reserve for a closed account");
            };
        };
    }

    private Reservation holdIfCovered(TransferId transferId, Money amount, Money available) {
        if (available.lessThan(amount)) {
            return new Reservation.Refused(
                "Balance is not enough, available: " + available + ", trying to reserve: " + amount
            );
        }
        return hold(transferId, amount);
    }

    private Reservation hold(TransferId transferId, Money amount) {
        return new Reservation.Reserved(Hold.active(transferId, id, amount));
    }

    /** OPEN -> CLOSING. No other conditions. */
    void startClosing() {
        requireCanMoveTo(AccountStatus.CLOSING);
        this.status = AccountStatus.CLOSING;
    }

    /** CLOSING -> CLOSED, once nothing is left on the account and nothing is held. */
    void finishClosing(Money balance, Money holdsCounting) {
        Objects.requireNonNull(balance, "balance");
        Objects.requireNonNull(holdsCounting, "holdsCounting");
        Posting.requireCurrency(balance, this);
        Posting.requireCurrency(holdsCounting, this);

        // Status first: for an account that isn't CLOSING, it is the real reason.
        requireCanMoveTo(AccountStatus.CLOSED);
        if (!holdsCounting.isZero()) {
            throw new IllegalStateException("Can't close, still held: " + holdsCounting);
        }
        if (!balance.isZero()) {
            throw new IllegalStateException("Can't close, balance is not 0: " + balance);
        }
        this.status = AccountStatus.CLOSED;
    }

    private void requireCanMoveTo(AccountStatus next) {
        if (!status.canMoveTo(next)) {
            throw new IllegalStateException(
                "Account status can't move from " + status.name() + " to " + next.name()
            );
        }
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
