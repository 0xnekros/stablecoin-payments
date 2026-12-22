package com._0xnekros.payments.ledger;

import java.util.Objects;

public record Payout(
        Account merchant,
        Account custody,
        Account feeRevenue,
        Money amount,
        Money fee
) implements Posting {

    public Payout {
        Objects.requireNonNull(merchant, "merchant");
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(feeRevenue, "feeRevenue");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(fee, "fee");

        Posting.requirePurpose(merchant, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requirePurpose(custody, AccountPurpose.CUSTODY_WALLET);
        Posting.requirePurpose(feeRevenue, AccountPurpose.FEE_REVENUE);
        Posting.requireCurrency(amount, merchant, custody, feeRevenue);
        Posting.requireCurrency(fee, merchant, custody, feeRevenue);

        Posting.requirePositive(amount, "amount");
        if (fee.isNegative()) {
            throw new IllegalArgumentException("fee must be >= 0, got " + fee);
        }
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        Transfer.Builder builder = Transfer.builder(id)
                .type(TransferType.PAYOUT)
                .debit(merchant.id(), amount.plus(fee))
                .credit(custody.id(), amount);

        if (fee.isPositive()) {
            builder.credit(feeRevenue.id(), fee);
        }

        return builder.post();
    }
}
