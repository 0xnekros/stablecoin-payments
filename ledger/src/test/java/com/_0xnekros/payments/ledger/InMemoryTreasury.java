package com._0xnekros.payments.ledger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * In-memory adapter for the Treasury port, until DM3.2. Every method is one "commit".
 * Behaves as InMemoryAccounts does, with the same test-only extras:
 *   beforeNextCheckedSave(r)   runs r once, right before the next saveWithHold
 *   conflicts()                how many saves failed with StaleVersionException so far
 */
final class InMemoryTreasury implements Treasury {

    private final VersionedStore<Currency, CompanyMoney> rows = new VersionedStore<>(UnaryOperator.identity());
    private final Map<TransferId, CompanyHold> holds = new LinkedHashMap<>();
    private Runnable beforeNextCheckedSave;
    private int conflicts;

    @Override
    public void open(CompanyMoney companyMoney) {
        rows.insert(companyMoney.currency(), companyMoney);
    }

    @Override
    public Loaded load(Currency currency) {
        VersionedStore.Loaded<CompanyMoney> l = rows.load(currency);
        return new Loaded(l.value(), l.version());
    }

    @Override
    public List<CompanyHold> activeHolds(Currency currency) {
        return holds.values().stream()
            .filter(h -> h.currency() == currency && h.status() == HoldStatus.ACTIVE)
            .toList();
    }

    @Override
    public Optional<CompanyHold> hold(TransferId transferId) {
        return Optional.ofNullable(holds.get(transferId));
    }

    @Override
    public void saveWithHold(CompanyMoney companyMoney, long loadedVersion, CompanyHold hold) {
        runHook();
        // As in Postgres: the guarded UPDATE runs first, the INSERT's primary key second.
        long current = rows.version(companyMoney.currency());
        if (current != loadedVersion) {
            conflicts++;
            throw new StaleVersionException(
                companyMoney.currency() + ": loaded version " + loadedVersion + ", now " + current);
        }
        refuseDuplicate(hold);
        rows.save(companyMoney.currency(), companyMoney, loadedVersion);
        holds.put(hold.transferId(), hold);
    }

    @Override
    public void bumpWithHold(CompanyHold hold) {
        refuseDuplicate(hold);
        VersionedStore.Loaded<CompanyMoney> l = rows.load(hold.currency());
        rows.save(hold.currency(), l.value(), l.version());
        holds.put(hold.transferId(), hold);
    }

    @Override
    public void release(TransferId transferId) {
        CompanyHold h = holds.get(transferId);
        if (h != null && h.status() == HoldStatus.ACTIVE) {
            holds.put(transferId, h.released());
        }
    }

    // ---- test extras ----

    void beforeNextCheckedSave(Runnable competingWrite) {
        this.beforeNextCheckedSave = competingWrite;
    }

    int conflicts() {
        return conflicts;
    }

    long version(Currency currency) {
        return rows.version(currency);
    }

    private void runHook() {
        Runnable r = beforeNextCheckedSave;
        beforeNextCheckedSave = null;
        if (r != null) {
            r.run();
        }
    }

    private void refuseDuplicate(CompanyHold hold) {
        if (holds.containsKey(hold.transferId())) {
            throw new IllegalStateException("duplicate key " + hold.transferId());
        }
    }
}
