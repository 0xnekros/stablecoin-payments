package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum AccountStatus {
    OPEN("open"),
    CLOSING("closing"),
    CLOSED("closed");

    private final String value;

    AccountStatus(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static AccountStatus fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (AccountStatus status : values()) {
            if (status.value.equals(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown AccountStatus value: " + value);
    }

    public boolean canMoveTo(AccountStatus next) {
        return switch (this) {
            case OPEN -> next == CLOSING;
            case CLOSING -> next == CLOSED;
            case CLOSED -> false;
        };
    }
}
