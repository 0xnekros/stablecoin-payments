package com._0xnekros.payments.ledger;

import java.util.Objects;

public record UnidentifiedAssignment(
        Account unidentified,
        Account merchant,
        Money amount
) implements Posting {

    public UnidentifiedAssignment {
        Objects.requireNonNull(unidentified, "unidentified");
        Objects.requireNonNull(merchant, "merchant");
        Objects.requireNonNull(amount, "amount");

        Posting.requirePurpose(unidentified, AccountPurpose.UNIDENTIFIED_PAYABLE);
        Posting.requirePurpose(merchant, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requireCurrency(amount, unidentified, merchant);

        Posting.requirePositive(amount, "amount");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.UNIDENTIFIED_ASSIGNMENT)
                .debit(unidentified.id(), amount)
                .credit(merchant.id(), amount)
                .post();
    }
}
