package com._0xnekros.payments.ledger;

import java.util.Objects;

public record TransferLink(TransferId to, LinkKind kind) {

    public TransferLink {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(kind, "kind");
    }
}
