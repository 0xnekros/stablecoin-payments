package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Optional;

/**
 * Port: posted transfers. Insert only. Unique on the transfer id and on the link (to, kind).
 * The in-memory adapter is in test sources until DM3.2; Postgres comes in D2.
 */
interface Transfers {

    /** A duplicate id or a duplicate link: IllegalStateException, nothing added. */
    void append(Transfer transfer);

    boolean exists(TransferId id);

    Optional<Transfer> find(TransferId id);

    /** Oldest first. */
    List<Transfer> all();
}
