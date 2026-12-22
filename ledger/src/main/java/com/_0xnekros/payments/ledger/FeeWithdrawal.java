package com._0xnekros.payments.ledger;

import java.util.Objects;

public record FeeWithdrawal(
        Account companyWallet,
        Account custody,
        Money amount
) implements Posting {

    public FeeWithdrawal {
        Objects.requireNonNull(companyWallet, "companyWallet");
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(amount, "amount");

        Posting.requirePurpose(companyWallet, AccountPurpose.COMPANY_WALLET);
        Posting.requirePurpose(custody, AccountPurpose.CUSTODY_WALLET);
        Posting.requireCurrency(amount, companyWallet, custody);

        Posting.requirePositive(amount, "amount");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.FEE_WITHDRAWAL)
                .debit(companyWallet.id(), amount)
                .credit(custody.id(), amount)
                .post();
    }
}
