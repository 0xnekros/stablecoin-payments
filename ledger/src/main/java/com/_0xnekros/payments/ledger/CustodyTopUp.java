package com._0xnekros.payments.ledger;

import java.util.Objects;

public record CustodyTopUp(
        Account custody,
        Account companyWallet,
        Money amount
) implements Posting {

    public CustodyTopUp {
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(companyWallet, "companyWallet");
        Objects.requireNonNull(amount, "amount");

        Posting.requirePurpose(custody, AccountPurpose.CUSTODY_WALLET);
        Posting.requirePurpose(companyWallet, AccountPurpose.COMPANY_WALLET);
        Posting.requireCurrency(amount, custody, companyWallet);

        Posting.requirePositive(amount, "amount");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.CUSTODY_TOP_UP)
                .debit(custody.id(), amount)
                .credit(companyWallet.id(), amount)
                .post();
    }
}
