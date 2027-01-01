package com._0xnekros.payments.ledger;

import java.util.List;

/**
 * A transfer's legs, set aside on company money until it posts or is released. Keyed by transfer id.
 * It holds no amount: company money has a clamp, so only the legs can be combined with other holds.
 */
record CompanyHold(TransferId transferId, Currency currency, List<Entry> entries, HoldStatus status) {

    // T9 stub: the compact constructor (nulls refused, entries non-empty and copied, all in `currency`) is missing.

    static CompanyHold active(Transfer transfer) {
        throw new UnsupportedOperationException("T9");
    }

    CompanyHold released() {
        throw new UnsupportedOperationException("T9");
    }

    boolean isActive() {
        throw new UnsupportedOperationException("T9");
    }

    boolean isReleased() {
        throw new UnsupportedOperationException("T9");
    }

    /** Same transfer id and the same entries (order ignored). */
    boolean matches(Transfer transfer) {
        throw new UnsupportedOperationException("T9");
    }
}
