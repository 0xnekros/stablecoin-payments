package com._0xnekros.payments.ledger;

import java.util.List;

/** Our own money in one currency: custody minus what we owe. The rule for spending it lives here. */
record CompanyMoney(Currency currency) {

    /** A company hold is needed when the transfer spends (spend > 0) or credits an owed account. */
    boolean needsHold(Transfer transfer, List<Account> accounts, Money spend) {
        throw new UnsupportedOperationException("T9");
    }

    /**
     * DECISION: Refused when spend > 0 and available − spend < 0, else Reserved(CompanyHold.active(transfer)).
     * FACT, CORRECTION: always Reserved. RAISE: IllegalArgumentException.
     * Currency mismatch: IllegalArgumentException.
     */
    CompanyReservation reserve(Transfer transfer, Money spend, Money available) {
        throw new UnsupportedOperationException("T9");
    }
}
