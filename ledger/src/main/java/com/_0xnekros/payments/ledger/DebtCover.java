package com._0xnekros.payments.ledger;

import java.util.Objects;

public record DebtCover(
        Account merchant,
        Account expense,
        Money amount
) implements Posting {

    public DebtCover {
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
                .type(TransferType.DEBT_COVER)
                .debit(expense.id(), amount)
                .credit(merchant.id(), amount)
                .post();
    }
}
