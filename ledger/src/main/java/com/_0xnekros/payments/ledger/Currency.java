package com._0xnekros.payments.ledger;

public enum Currency {
    // fiat: scale = ISO 4217 minor units
    USD(2),
    EUR(2),
    AZN(2),
    JPY(0),
    KWD(3),

    // stablecoins: scale = token decimals on the chain
    USDC(6),
    EURC(6);

    private final int scale;

    Currency(int scale) {
        this.scale = scale;
    }

    public int scale() {
        return scale;
    }
}
