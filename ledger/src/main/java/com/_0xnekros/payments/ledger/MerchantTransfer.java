package com._0xnekros.payments.ledger;

import java.util.Objects;

public record MerchantTransfer(
        Account from,
        Account to,
        Money amount
) implements Posting {

    public MerchantTransfer {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(amount, "amount");

        Posting.requirePurpose(from, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requirePurpose(to, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requireCurrency(amount, from, to);

        Posting.requirePositive(amount, "amount");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.MERCHANT_TRANSFER)
                .debit(from.id(), amount)
                .credit(to.id(), amount)
                .post();
    }
}
