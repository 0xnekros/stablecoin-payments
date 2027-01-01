package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Optional;

/**
 * Port: company money per currency and its holds, which live together. Every write is one commit.
 * Mirrors Accounts. The in-memory adapter is in test sources until DM3.2; Postgres comes in D2.
 */
interface Treasury {

    /** Company money as loaded, with the version its next checked save is checked against. */
    record Loaded(CompanyMoney companyMoney, long version) {
    }

    /** INSERT, version 1. Twice: IllegalStateException. */
    void open(CompanyMoney companyMoney);

    /** Not opened: the same exception as Accounts.load for an unknown id. */
    Loaded load(Currency currency);

    List<CompanyHold> activeHolds(Currency currency);

    Optional<CompanyHold> hold(TransferId transferId);

    /** A DECISION's hold, one commit: version check + version + 1 + INSERT hold. Else StaleVersionException. */
    void saveWithHold(CompanyMoney companyMoney, long loadedVersion, CompanyHold hold);

    /** A fact's or correction's hold, one commit: version + 1 with no check + INSERT hold. Never conflicts. */
    void bumpWithHold(CompanyHold hold);

    /** Marks the hold RELEASED. Version untouched. Unknown or already released: nothing happens. */
    void release(TransferId transferId);
}
