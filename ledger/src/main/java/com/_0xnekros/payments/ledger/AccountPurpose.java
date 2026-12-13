package com._0xnekros.payments.ledger;

/*
 *   CUSTODY_WALLET     asset: the stablecoins we hold on chain for merchants
 *   MERCHANT_PAYABLE   liability: what we owe one merchant, one account per merchant and currency
 *   FEE_REVENUE        revenue: the fees we earn
 */
public enum AccountPurpose {
    CUSTODY_WALLET,
    MERCHANT_PAYABLE,
    FEE_REVENUE;

    public Direction normalSide() {
        return switch (this) {
            case CUSTODY_WALLET -> Direction.DEBIT;
            case MERCHANT_PAYABLE, FEE_REVENUE -> Direction.CREDIT;
        };
    }
}
