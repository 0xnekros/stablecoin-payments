package com._0xnekros.payments.ledger;

public enum AccountStatus {
    OPEN,
    CLOSED;

    public boolean canMoveTo(AccountStatus next) {
        return switch (this) {
            case OPEN -> next == CLOSED;
            case CLOSED -> false;
        };
    }
}
