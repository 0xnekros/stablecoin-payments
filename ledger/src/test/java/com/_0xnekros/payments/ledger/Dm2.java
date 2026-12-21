package com._0xnekros.payments.ledger;

/**
 * DM2-lab, given. The words the DM2-lab tests speak. Your main code doesn't have to use them:
 * Dm2Support translates. Re-running the setup script rewrites this file.
 */
final class Dm2 {

    private Dm2() {
    }

    /**
     * The four groups from T3 (17 Dec). Map your own group to these in Dm2Support.group.
     *   DECISION    we choose, so we can refuse: guarded
     *   FACT        an outside fact (a reorg): always posts, even below 0, and raises an alert
     *   CORRECTION  fixes our own mistake: always posts, even below 0, and raises an alert
     *   RAISE       only raises balances: always posts
     */
    enum Group { DECISION, FACT, CORRECTION, RAISE }

    /** Why a transfer is reversed (T6, 21 Dec). */
    enum Reason { REORG, MISTAKE }

    /** What one load + decide produced. Nothing is saved yet in either case. */
    sealed interface Decision permits Refused, Staged {
    }

    /** The decision said no: not enough money, or the status doesn't allow it. */
    record Refused(String reason) implements Decision {
    }

    /**
     * The decision said yes, from what was loaded.
     * transferId = the id the transfer will get when it's posted.
     * handle     = whatever your save / post / release need (loaded versions, the hold, the transfer).
     */
    record Staged(TransferId transferId, Object handle) implements Decision {
    }

    /**
     * save() found that something the decision read has changed since it was loaded.
     * A conflict, not a refusal: load and decide again, and the answer may be yes or no.
     */
    static final class StaleVersion extends RuntimeException {
        StaleVersion(String message) {
            super(message);
        }
    }
}
