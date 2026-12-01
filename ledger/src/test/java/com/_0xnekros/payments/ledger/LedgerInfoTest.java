package com._0xnekros.payments.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LedgerInfoTest {
    @Test
    void nameIsLedger() {
        assertEquals("ledger", LedgerInfo.name());
    }
}
