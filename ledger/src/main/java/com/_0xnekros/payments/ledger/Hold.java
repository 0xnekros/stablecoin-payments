package com._0xnekros.payments.ledger;

import java.util.Objects;

/**
 * Money set aside on one account for one transfer, between reserve and release.
 * Keyed by the transfer id: one hold per transfer.
 */
record Hold(TransferId transferId, AccountId account, Money amount, HoldStatus status) {

    Hold {
        Objects.requireNonNull(transferId, "transferId");
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(status, "status");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("a hold must be positive: " + amount);
        }
    }

    static Hold active(TransferId transferId, AccountId account, Money amount) {
        return new Hold(transferId, account, amount, HoldStatus.ACTIVE);
    }

    Hold released() {
        return new Hold(transferId, account, amount, HoldStatus.RELEASED);
    }

    boolean isActive() {
        return status == HoldStatus.ACTIVE;
    }

    boolean isReleased() {
        return status == HoldStatus.RELEASED;
    }
}
