package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum ReversalReason {
    REORG("reorg"),
    MISTAKE("mistake");

    private final String value;

    ReversalReason(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static ReversalReason fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (ReversalReason reason : values()) {
            if (reason.value.equals(value)) {
                return reason;
            }
        }
        throw new IllegalArgumentException("Unknown ReversalReason value: " + value);
    }

    @Override
    public String toString() {
        return value;
    }
}
