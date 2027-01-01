package com._0xnekros.payments.ledger;

/**
 *   DECISION    we choose, so we can refuse: guarded
 *   FACT        an outside fact (a reorg): always posts, even below 0, and raises an alert
 *   CORRECTION  fixes our own mistake: always posts, even below 0, and raises an alert
 *   RAISE       only raises balances: always posts
 */
public enum TransferGroup {
    DECISION,
    FACT,
    CORRECTION,
    RAISE
}
