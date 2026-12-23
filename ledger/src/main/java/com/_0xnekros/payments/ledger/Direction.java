package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum Direction {
    DEBIT("debit"),
    CREDIT("credit");

    private final String value;

    Direction(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static Direction fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (Direction direction : values()) {
            if (direction.value.equals(value)) {
                return direction;
            }
        }
        throw new IllegalArgumentException("Unknown Direction value: " + value);
    }
}
