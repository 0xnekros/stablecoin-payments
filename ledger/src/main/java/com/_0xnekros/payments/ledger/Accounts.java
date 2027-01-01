package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Optional;

/**
 * Port: accounts and their holds, which live together. Every write method is one commit.
 * The in-memory adapter is in test sources until DM3.2; Postgres comes in D2.
 */
interface Accounts {

    /** An account as loaded, with the version its next save is checked against. */
    record Loaded(Account account, long version) {
    }

    /** INSERT, version 1. */
    void open(Account account);

    /** A copy: changing it changes nothing stored until a save. */
    Loaded load(AccountId id);

    /** Every account in this currency, whatever its purpose or status. Copies, as in load. */
    List<Account> all(Currency currency);

    List<Hold> activeHolds(AccountId account);

    Optional<Hold> hold(TransferId transferId);

    /** Status change: UPDATE ... WHERE version = loadedVersion, version + 1. Else StaleVersionException. */
    void save(Account account, long loadedVersion);

    /** A decision's reserve, one commit: version check + version + 1 + INSERT hold. Else StaleVersionException. */
    void saveWithHold(Account account, long loadedVersion, Hold hold);

    /** A fact's reserve, one commit: version + 1 with no check + INSERT hold. Never conflicts. */
    void bumpWithHold(AccountId account, Hold hold);

    /** Marks the hold RELEASED. Version untouched. Unknown or already released: nothing happens. */
    void release(TransferId transferId);
}
