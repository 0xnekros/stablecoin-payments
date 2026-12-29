package com._0xnekros.payments.ledger;

/**
 * A save found that the row changed since it was loaded. A conflict, not a refusal:
 * load and decide again, and the answer may be yes or no.
 */
final class StaleVersionException extends RuntimeException {
    StaleVersionException(String message) {
        super(message);
    }
}
