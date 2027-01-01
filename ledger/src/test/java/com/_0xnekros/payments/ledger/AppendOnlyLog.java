package com._0xnekros.payments.ledger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * In-memory stand-in for a table that is only INSERTed into, with UNIQUE constraints, until the
 * repository port and its in-memory adapter exist.
 *
 *   new AppendOnlyLog<Transfer>(Transfer::id, t -> ...)   each function is one UNIQUE column
 *
 * A key function may return null: no value, never a duplicate (like NULL in a UNIQUE column).
 * A row whose key is already taken is refused with IllegalStateException("duplicate key ..."),
 * and nothing is added.
 */
final class AppendOnlyLog<T> {

    private final List<T> rows = new ArrayList<>();
    private final List<Function<T, ?>> uniqueKeys;
    private final List<Set<Object>> taken = new ArrayList<>();

    @SafeVarargs
    AppendOnlyLog(Function<T, ?>... uniqueKeys) {
        this.uniqueKeys = List.of(uniqueKeys);
        this.uniqueKeys.forEach(k -> taken.add(new HashSet<>()));
    }

    void append(T row) {
        Objects.requireNonNull(row, "row");
        for (int i = 0; i < uniqueKeys.size(); i++) {
            Object key = uniqueKeys.get(i).apply(row);
            if (key != null && taken.get(i).contains(key)) {
                throw new IllegalStateException("duplicate key " + key);
            }
        }
        for (int i = 0; i < uniqueKeys.size(); i++) {
            Object key = uniqueKeys.get(i).apply(row);
            if (key != null) {
                taken.get(i).add(key);
            }
        }
        rows.add(row);
    }

    /** All rows, oldest first. A copy: changing it changes nothing here. */
    List<T> all() {
        return List.copyOf(rows);
    }
}
