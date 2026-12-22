package com._0xnekros.payments.ledger;

import java.util.Objects;

public record Reversal(
        Transfer original,
        ReversalReason reason
) implements Posting {

    public Reversal {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(reason, "reason");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        TransferType type = switch (reason) {
            case REORG -> TransferType.REORG_REVERSAL;
            case MISTAKE -> TransferType.MISTAKE_REVERSAL;
        };

        Transfer.Builder builder = Transfer.builder(id)
                .type(type)
                .link(new TransferLink(original.id(), LinkKind.REVERSES));

        if (reason == ReversalReason.REORG) {
            original.txHash().ifPresent(builder::txHash);
        }

        for (Entry entry : original.entries()) {
            if (entry.direction() == Direction.DEBIT) {
                builder.credit(entry.account(), entry.amount());
            } else {
                builder.debit(entry.account(), entry.amount());
            }
        }

        return builder.post();
    }
}
