package com._0xnekros.payments.ledger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * In-memory adapter for the Accounts port, until DM3.2. Every method is one "commit".
 *
 * Two test-only extras, to make races without threads:
 *   beforeNextCheckedSave(r)   runs r once, right before the next save or saveWithHold:
 *                              "another request lands between this one's load and its save"
 *   conflicts()                how many saves failed with StaleVersionException so far
 */
final class InMemoryAccounts implements Accounts {

    private final VersionedStore<AccountId, Account> rows = new VersionedStore<>(InMemoryAccounts::copy);
    private final Map<TransferId, Hold> holds = new LinkedHashMap<>();
    private Runnable beforeNextCheckedSave;
    private int conflicts;

    private static Account copy(Account a) {
        return Account.restore(a.id(), a.currency(), a.purpose(), a.status());
    }

    @Override
    public void open(Account account) {
        rows.insert(account.id(), account);
    }

    @Override
    public Loaded load(AccountId id) {
        VersionedStore.Loaded<Account> l = rows.load(id);
        return new Loaded(l.value(), l.version());
    }

    @Override
    public List<Account> all(Currency currency) {
        return rows.all().stream().filter(account -> account.currency() == currency).toList();
    }

    @Override
    public List<Hold> activeHolds(AccountId account) {
        return holds.values().stream()
            .filter(h -> h.account().equals(account) && h.status() == HoldStatus.ACTIVE)
            .toList();
    }

    @Override
    public Optional<Hold> hold(TransferId transferId) {
        return Optional.ofNullable(holds.get(transferId));
    }

    @Override
    public void save(Account account, long loadedVersion) {
        runHook();
        checkedSave(account, loadedVersion);
    }

    @Override
    public void saveWithHold(Account account, long loadedVersion, Hold hold) {
        runHook();
        // As in Postgres: the guarded UPDATE runs first, the INSERT's primary key second.
        long current = rows.version(account.id());
        if (current != loadedVersion) {
            conflicts++;
            throw new StaleVersionException(account.id() + ": loaded version " + loadedVersion + ", now " + current);
        }
        refuseDuplicate(hold);
        checkedSave(account, loadedVersion);
        holds.put(hold.transferId(), hold);
    }

    @Override
    public void bumpWithHold(AccountId account, Hold hold) {
        refuseDuplicate(hold);
        VersionedStore.Loaded<Account> l = rows.load(account);
        rows.save(account, l.value(), l.version());
        holds.put(hold.transferId(), hold);
    }

    @Override
    public void release(TransferId transferId) {
        Hold h = holds.get(transferId);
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

    long version(AccountId id) {
        return rows.version(id);
    }

    private void runHook() {
        Runnable r = beforeNextCheckedSave;
        beforeNextCheckedSave = null;
        if (r != null) {
            r.run();
        }
    }

    private void checkedSave(Account account, long loadedVersion) {
        try {
            rows.save(account.id(), account, loadedVersion);
        } catch (StaleVersionException e) {
            conflicts++;
            throw e;
        }
    }

    private void refuseDuplicate(Hold hold) {
        if (holds.containsKey(hold.transferId())) {
            throw new IllegalStateException("duplicate key " + hold.transferId());
        }
    }
}
