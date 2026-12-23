package com._0xnekros.payments.ledger;

import java.util.Objects;

record Deposit(
        Account custody,
        Account merchant,
        Account feeRevenue,
        Money gross,
        Money fee,
        String txHash
) implements Posting {

    public Deposit {
        Objects.requireNonNull(custody, "custody");
        Objects.requireNonNull(merchant, "merchant");
        Objects.requireNonNull(feeRevenue, "feeRevenue");
        Objects.requireNonNull(gross, "gross");
        Objects.requireNonNull(fee, "fee");
        Objects.requireNonNull(txHash, "txHash");
        if (txHash.isBlank()) {
            throw new IllegalArgumentException("txHash must not be blank");
        }

        Posting.requirePurpose(custody, AccountPurpose.CUSTODY_WALLET);
        Posting.requirePurpose(merchant, AccountPurpose.MERCHANT_PAYABLE);
        Posting.requirePurpose(feeRevenue, AccountPurpose.FEE_REVENUE);
        Posting.requireCurrency(gross, custody, merchant, feeRevenue);
        Posting.requireCurrency(fee, custody, merchant, feeRevenue);

        Posting.requirePositive(gross, "gross");
        if (fee.isNegative() || fee.greaterThanOrEqual(gross)) {
            throw new IllegalArgumentException("fee must be >= 0 and < gross: fee " + fee + ", gross " + gross);
        }
    }

    @Override
    public Transfer toTransfer(TransferId id) {
        Transfer.Builder builder = Transfer.builder(id)
                .type(TransferType.DEPOSIT)
                .txHash(txHash)
                .debit(custody.id(), gross)
                .credit(merchant.id(), gross.minus(fee));

        if (fee.isPositive()) {
            builder.credit(feeRevenue.id(), fee);
        }

        return builder.post();
    }
}
