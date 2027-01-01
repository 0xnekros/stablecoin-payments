package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Optional;

/** In-memory adapter for the Transfers port, until DM3.2. Unique on the id and on the link (to, kind). */
final class InMemoryTransfers implements Transfers {

    private final AppendOnlyLog<Transfer> log = new AppendOnlyLog<>(Transfer::id, t -> t.link().orElse(null));

    @Override
    public void append(Transfer transfer) {
        log.append(transfer);
    }

    @Override
    public boolean exists(TransferId id) {
        return find(id).isPresent();
    }

    @Override
    public Optional<Transfer> find(TransferId id) {
        return log.all().stream().filter(t -> t.id().equals(id)).findFirst();
    }

    @Override
    public List<Transfer> all() {
        return log.all();
    }
}
