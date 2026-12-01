package com._0xnekros.payments.ledger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Step 3 placeholder: proves app → ledger wiring. Replaced by the real Ledger in step 4. */
public final class LedgerInfo {
    private static final Logger log = LoggerFactory.getLogger(LedgerInfo.class);

    private LedgerInfo() {}

    public static String name() {
        log.info("ledger module loaded");
        return "ledger";
    }
}
