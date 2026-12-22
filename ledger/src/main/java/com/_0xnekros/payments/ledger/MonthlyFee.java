package com._0xnekros.payments.ledger;

import java.util.Objects;

public record MonthlyFee(
        Account merchant,
        Account feeRevenue,
        Money fee
) implements Posting {

    public MonthlyFee {
        Objects.requireNonNull(merchant, "merchant");
        Objects.requireNonNull(feeRevenue, "feeRevenue");
        Objects.requireNonNull(fee, "fee");

        Posting.requirePurpose(merchant, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requirePurpose(feeRevenue, AccountPurpose.FEE_REVENUE);
        Posting.requireCurrency(fee, merchant, feeRevenue);

        Posting.requirePositive(fee, "fee");
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        return Transfer.builder(id)
                .type(TransferType.MONTHLY_FEE)
                .debit(merchant.id(), fee)
                .credit(feeRevenue.id(), fee)
                .post();
    }
}
