package com._0xnekros.payments.ledger;

import java.util.Objects;

/**
 *   DECISION    we choose, so we can refuse: guarded
 *   FACT        an outside fact (a reorg): always posts, even below 0, and raises an alert
 *   CORRECTION  fixes our own mistake: always posts, even below 0, and raises an alert
 *   RAISE       only raises balances: always posts
 */
public enum TransferGroup {
    DECISION("decision"),
    FACT("fact"),
    CORRECTION("correction"),
    RAISE("raise");

    private final String value;

    TransferGroup(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static TransferGroup fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (TransferGroup group : values()) {
            if (group.value.equals(value)) {
                return group;
            }
        }
        throw new IllegalArgumentException("Unknown TransferGroup value: " + value);
    }

    @Override
    public String toString() {
        return value;
    }
}
