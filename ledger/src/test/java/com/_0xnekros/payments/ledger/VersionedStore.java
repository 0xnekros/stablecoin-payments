package com._0xnekros.payments.ledger;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * In-memory stand-in for a table with a version column, until the repository port and its
 * in-memory adapter exist:
 *
 *   load(k)          SELECT value, version FROM rows WHERE key = ?
 *   save(k, v, 7)    UPDATE rows SET value = ?, version = 8 WHERE key = ? AND version = 7
 *                    0 rows updated -> StaleVersion
 *
 * load() returns a COPY, made with the function passed in. Two loads must give two separate
 * objects, or the second decision sees the first one's changes before anything was saved.
 * For a value that never changes after loading, pass UnaryOperator.identity().
 * Not thread-safe: races are simulated as two loads, then two saves, in one thread.
 */
final class VersionedStore<K, V> {

    /** save() found a newer version than the one loaded. Load and decide again. */
    static final class StaleVersion extends RuntimeException {
        StaleVersion(String message) {
            super(message);
        }
    }

    record Loaded<V>(V value, long version) {
    }

    private record Row<V>(V value, long version) {
    }

    private final Map<K, Row<V>> rows = new HashMap<>();
    private final UnaryOperator<V> copy;

    VersionedStore(UnaryOperator<V> copy) {
        this.copy = Objects.requireNonNull(copy, "copy");
    }

    /** INSERT. Version 1. */
    void insert(K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        if (rows.containsKey(key)) {
            throw new IllegalStateException("duplicate key " + key);
        }
        rows.put(key, new Row<>(copy.apply(value), 1));
    }

    Loaded<V> load(K key) {
        Row<V> row = rows.get(key);
        if (row == null) {
            throw new IllegalArgumentException("no row " + key);
        }
        return new Loaded<>(copy.apply(row.value()), row.version());
    }

    /** UPDATE ... WHERE version = expectedVersion. Stores a copy, version + 1. */
    void save(K key, V value, long expectedVersion) {
        Objects.requireNonNull(value, "value");
        Row<V> row = rows.get(key);
        if (row == null) {
            throw new IllegalArgumentException("no row " + key);
        }
        if (row.version() != expectedVersion) {
            throw new StaleVersion(key + ": loaded version " + expectedVersion + ", now " + row.version());
        }
        rows.put(key, new Row<>(copy.apply(value), expectedVersion + 1));
    }

    long version(K key) {
        return load(key).version();
    }
}
