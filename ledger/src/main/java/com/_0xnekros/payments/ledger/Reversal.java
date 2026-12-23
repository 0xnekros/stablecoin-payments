package com._0xnekros.payments.ledger;

import java.util.Objects;

record Reversal(
        Transfer original,
        ReversalReason reason
) implements Posting {

    public Reversal {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(reason, "reason");

        boolean originalIsReversal = switch (original.type()) {
            case REORG_REVERSAL, MISTAKE_REVERSAL -> true;
            default -> false;
        };
        if (originalIsReversal) {
            throw new IllegalArgumentException("cannot reverse a reversal: " + original.id().value());
        }
        if (reason == ReversalReason.REORG && original.txHash().isEmpty()) {
            throw new IllegalArgumentException("a reorg reversal needs the original's tx hash");
        }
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
            builder.txHash(original.txHash().orElseThrow(() -> new IllegalStateException("txHash should be present")));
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
