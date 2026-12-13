package com._0xnekros.payments.ledger;

import java.math.BigDecimal;

/** Test helper: "100.50" -> Money in minor units. Given. */
final class Amounts {

    private Amounts() {
    }

    static Money usdc(String amount) {
        return of(amount, Currency.USDC);
    }

    static Money eurc(String amount) {
        return of(amount, Currency.EURC);
    }

    static Money of(String amount, Currency currency) {
        return Money.ofMinor(new BigDecimal(amount).movePointRight(currency.scale()).longValueExact(), currency);
    }
}
