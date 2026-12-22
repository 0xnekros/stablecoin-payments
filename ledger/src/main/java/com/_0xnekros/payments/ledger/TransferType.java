package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum TransferType {
    DEPOSIT("deposit"),
    UNIDENTIFIED_DEPOSIT("unidentified_deposit"),
    CUSTODY_TOP_UP("custody_top_up"),
    PAYOUT("payout"),
    MERCHANT_TRANSFER("merchant_transfer"),
    MONTHLY_FEE("monthly_fee"),
    UNIDENTIFIED_ASSIGNMENT("unidentified_assignment"),
    FEE_WITHDRAWAL("fee_withdrawal"),
    MERCHANT_CREDIT("merchant_credit"),
    DEBT_COVER("debt_cover"),
    REORG_REVERSAL("reorg_reversal"),
    MISTAKE_REVERSAL("mistake_reversal");

    private final String value;

    TransferType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static TransferType fromValue(String value) {
        Objects.requireNonNull(value, "value");
        for (TransferType type : values()) {
            if (type.value.equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown TransferType value: " + value);
    }

    public TransferGroup group() {
        return switch (this) {
            case DEPOSIT, UNIDENTIFIED_DEPOSIT, CUSTODY_TOP_UP -> TransferGroup.RAISE;
            case REORG_REVERSAL -> TransferGroup.FACT;
            case MISTAKE_REVERSAL -> TransferGroup.CORRECTION;
            case PAYOUT, MERCHANT_TRANSFER, MONTHLY_FEE, UNIDENTIFIED_ASSIGNMENT,
                 FEE_WITHDRAWAL, MERCHANT_CREDIT, DEBT_COVER -> TransferGroup.DECISION;
        };
    }

    @Override
    public String toString() {
        return value;
    }
}
