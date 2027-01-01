package com._0xnekros.payments.ledger;

import java.util.Objects;

public enum Currency {
    // fiat: scale = ISO 4217 minor units
    USD(2, "USD"),
    EUR(2, "EUR"),
    AZN(2, "AZN"),
    JPY(0, "JPY"),
    KWD(3, "KWD"),

    // stablecoins: scale = token decimals on the chain
    USDC(6, "USDC"),
    EURC(6, "EURC");

    private final int scale;
    private final String code;

    Currency(int scale, String code) {
        this.scale = scale;
        this.code = code;
    }

    public int scale() {
        return scale;
    }

    public String value() {
        return code;
    }

    public static Currency fromValue(String code) {
        Objects.requireNonNull(code, "code");
        for (Currency currency : values()) {
            if (currency.code.equals(code)) {
                return currency;
            }
        }
        throw new IllegalArgumentException("Unknown Currency code: " + code);
    }
}
