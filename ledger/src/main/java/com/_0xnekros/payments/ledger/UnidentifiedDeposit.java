package com._0xnekros.payments.ledger;

import java.util.Objects;

public record UnidentifiedDeposit(
        Account custody,
        Account unidentified,
        Money gross,
        String txHash
) implements Posting {

    public UnidentifiedDeposit {
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(unidentified, "unidentified");
        Objects.requireNonNull(gross, "gross");
        Objects.requireNonNull(txHash, "txHash");

        Posting.requirePurpose(custody, AccountPurpose.CUSTODY_WALLET);
        Posting.requirePurpose(unidentified, AccountPurpose.UNIDENTIFIED_PAYABLE);
        Posting.requireCurrency(gross, custody, unidentified);

        Posting.requirePositive(gross, "gross");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.UNIDENTIFIED_DEPOSIT)
                .txHash(txHash)
                .debit(custody.id(), gross)
                .credit(unidentified.id(), gross)
                .post();
    }
}
