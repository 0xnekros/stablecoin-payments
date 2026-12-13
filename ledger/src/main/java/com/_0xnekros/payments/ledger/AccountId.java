package com._0xnekros.payments.ledger;

import java.util.Objects;
import java.util.UUID;

public record AccountId(UUID value) {

    public AccountId {
        Objects.requireNonNull(value, "value must be not null");
    }

    public static AccountId newId() {
        return new AccountId(UUID.randomUUID());
    }
}
