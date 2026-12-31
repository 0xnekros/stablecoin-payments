package com._0xnekros.payments.ledger;

import java.util.List;

/** Domain service: company money and what can be spent. Pure: everything is handed in. */
final class CompanyAvailable {

    private CompanyAvailable() {
    }

    /** Σ custody − Σ max(owed, 0) over the accounts of this currency, from posted entries. */
    static Money of(Currency currency, List<Account> accounts, List<Transfer> posted) {
        throw new UnsupportedOperationException("T9");
    }

    /** of(...) after adding the lowering legs of the ACTIVE holds whose transfer isn't posted. */
    static Money available(Currency currency, List<Account> accounts, List<CompanyHold> holds, List<Transfer> posted) {
        throw new UnsupportedOperationException("T9");
    }

    /**
     * available − (the same view plus ALL of the transfer's legs).
     * The transfer's own hold, if it is among `holds`, is left out of the view.
     */
    static Money spend(Transfer transfer, List<Account> accounts, List<CompanyHold> holds, List<Transfer> posted) {
        throw new UnsupportedOperationException("T9");
    }
}
