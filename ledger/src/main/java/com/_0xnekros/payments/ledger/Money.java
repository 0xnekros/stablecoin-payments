package com._0xnekros.payments.ledger;

import java.math.BigDecimal;
import java.util.Objects;

public record Money(long minor, Currency currency) {

    public Money {
        Objects.requireNonNull(currency, "currency must not be null");
    }

    public static Money ofMinor(final long minor, final Currency currency) {
        return new Money(minor, currency);
    }

    public static Money zero(final Currency currency) {
        return new Money(0, currency);
    }

    public Money negate() {
        return new Money(Math.negateExact(minor), currency);
    }

    public Money plus(final Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(minor, other.minor), currency);
    }

    public Money minus(final Money other) {
        requireSameCurrency(other);
        return new Money(Math.subtractExact(minor, other.minor), currency);
    }

    public boolean isPositive() {
        return minor > 0;
    }

    public boolean isNegative() {
        return minor < 0;
    }

    public boolean isZero() {
        return minor == 0;
    }

    public boolean greaterThan(final Money other) {
        return compare(other) > 0;
    }

    public boolean lessThan(final Money other) {
        return compare(other) < 0;
    }

    public boolean greaterThanOrEqual(final Money other) {
        return compare(other) >= 0;
    }

    public boolean lessThanOrEqual(final Money other) {
        return compare(other) <= 0;
    }

    @Override
    public String toString() {
        return currency.name() + " " + BigDecimal.valueOf(minor, currency.scale()).toPlainString();
    }

    private int compare(final Money other) {
        requireSameCurrency(other);
        return Long.compare(minor, other.minor);
    }

    private void requireSameCurrency(final Money other) {
        Objects.requireNonNull(other, "other must not be null");
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                    "currency mismatch: " + currency.name() + " vs " + other.currency.name());
        }
    }
}
