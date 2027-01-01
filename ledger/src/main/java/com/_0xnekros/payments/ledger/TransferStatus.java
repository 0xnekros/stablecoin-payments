package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum TransferStatus {
    POSTED("posted");

    private final String value;

    TransferStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static TransferStatus fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (TransferStatus status : values()) {
            if (status.value.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown TransferStatus value: " + value);
    }
}
