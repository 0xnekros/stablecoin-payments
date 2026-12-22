package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum LinkKind {
    REVERSES("reverses"),
    REPLACES("replaces");

    private final String value;

    LinkKind(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static LinkKind fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (LinkKind kind : values()) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("Unknown LinkKind value: " + value);
    }

    @Override
    public String toString() {
        return value;
    }
}
