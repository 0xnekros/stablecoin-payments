package com._0xnekros.payments.ledger;

/*
 * What an account is for. Given, except normalSide() which is T6.
 *
 *   CUSTODY_WALLET     asset: the stablecoins we hold on chain for merchants
 *   MERCHANT_PAYABLE   liability: what we owe one merchant, one account per merchant and currency
 *   FEE_REVENUE        revenue: the fees we earn
 */
public enum AccountPurpose {
    CUSTODY_WALLET,
    MERCHANT_PAYABLE,
    FEE_REVENUE;

    /*
     * TODO(T6): the side on which this account's balance grows ("normal side").
     * Assets grow on the DEBIT side; liabilities and revenue grow on the CREDIT side.
     *
     * Check: ./gradlew :ledger:test --tests '*TrialBalanceTest'
     */
    public Direction normalSide() {
        throw new UnsupportedOperationException("TODO(T6)");
    }
}
