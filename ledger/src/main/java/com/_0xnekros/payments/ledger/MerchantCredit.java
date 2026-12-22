package com._0xnekros.payments.ledger;

import java.util.Objects;

public record MerchantCredit(
        Account merchant,
        Account expense,
        Money amount
) implements Posting {

    public MerchantCredit {
        Objects.requireNonNull(merchant, "merchant");
        Objects.requireNonNull(expense, "expense");
        Objects.requireNonNull(amount, "amount");

        Posting.requirePurpose(merchant, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requirePurpose(expense, AccountPurpose.MERCHANT_CREDITS_EXPENSE);
        Posting.requireCurrency(amount, merchant, expense);

        Posting.requirePositive(amount, "amount");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.MERCHANT_CREDIT)
                .debit(expense.id(), amount)
                .credit(merchant.id(), amount)
                .post();
    }
}
