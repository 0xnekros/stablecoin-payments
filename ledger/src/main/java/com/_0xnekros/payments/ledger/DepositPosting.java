package com._0xnekros.payments.ledger;

public final class DepositPosting {

    private DepositPosting() {
    }

    public static Transfer deposit(
            final TransferId id,
            final Account custody,
            final Account merchant,
            final Account feeRevenue,
            final Money gross,
            final Money fee
    ) {
        if (
            custody.purpose() != AccountPurpose.CUSTODY_WALLET ||
            merchant.purpose() != AccountPurpose.MERCHANT_PAYABLE ||
            feeRevenue.purpose() != AccountPurpose.FEE_REVENUE
        ) {
            throw new IllegalArgumentException(
                "Account purpose is wrong. Custody account purpose = " + custody.purpose() + ". Merchant account purpose = " + merchant.purpose() + ". FeeRevenue account purpose = " + feeRevenue.purpose()
            );
        }

        if (
            custody.currency() != gross.currency() ||
            merchant.currency() != gross.currency() ||
            feeRevenue.currency() != gross.currency() ||
            fee.currency() != gross.currency()
        ) {
            throw new IllegalArgumentException("Every account and fee currency must equal gross currency");
        }

        if (fee.greaterThanOrEqual(gross) || fee.isNegative()) {
            throw new IllegalArgumentException("fee must be >= 0 and < gross: fee " + fee + ", gross " + gross);
        }

        final Transfer.Builder builder = Transfer.builder(id)
            .debit(custody.id(), gross)
            .credit(merchant.id(), gross.minus(fee));

        if (fee.isPositive()) {
            builder.credit(feeRevenue.id(), fee);
        }

        return builder.post();
    }
}
