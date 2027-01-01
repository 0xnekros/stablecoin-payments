package com._0xnekros.payments.ledger;

import java.util.Objects;

/*
 *   CUSTODY_WALLET     asset: the stablecoins we hold on chain for merchants
 *   MERCHANT_PAYABLE   liability: what we owe one merchant, one account per merchant and currency
 *   FEE_REVENUE        revenue: the fees we earn
 *   UNIDENTIFIED_PAYABLE      liability: incoming funds not yet credited to a merchant
 *   COMPANY_WALLET            asset: the company's own on-chain wallet
 *   MERCHANT_CREDITS_EXPENSE  expense: credits granted to merchants
 *
 * Each constant carries a stable string value; that value — never the ordinal —
 * is what gets persisted to the database.
 */
public enum AccountPurpose {
    CUSTODY_WALLET("custody_wallet", Direction.DEBIT),
    MERCHANT_PAYABLE("merchant_payable", Direction.CREDIT),
    FEE_REVENUE("fee_revenue", Direction.CREDIT),
    UNIDENTIFIED_PAYABLE("unidentified_payable", Direction.CREDIT),
    COMPANY_WALLET("company_wallet", Direction.DEBIT),
    MERCHANT_CREDITS_EXPENSE("merchant_credits_expense", Direction.DEBIT);

    private final String code;
    private final Direction normalSide;

    AccountPurpose(String code, Direction normalSide) {
        this.code = code;
        this.normalSide = normalSide;
    }

    public String code() {
        return code;
    }

    public Direction normalSide() {
        return normalSide;
    }

    /** Money we owe someone else: a debit needs a hold first. */
    public boolean isOwed() {
        return switch (this) {
            case MERCHANT_PAYABLE, UNIDENTIFIED_PAYABLE -> true;
            case CUSTODY_WALLET, COMPANY_WALLET, FEE_REVENUE, MERCHANT_CREDITS_EXPENSE -> false;
        };
    }

    public static AccountPurpose fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (AccountPurpose purpose : values()) {
            if (purpose.code.equals(value)) {
                return purpose;
            }
        }
        throw new IllegalArgumentException("Unknown AccountPurpose value: " + value);
    }
}
