package com._0xnekros.payments.ledger;

import java.util.*;

public final class Transfer {

    public static final int MIN_ENTRIES = 2;
    public static final int MAX_ENTRIES = 10;

    private final TransferId id;
    private final List<Entry> entries;
    private final TransferStatus status;
    private final TransferType type;
    private final String txHash;
    private final TransferLink link;

    private Transfer(
            TransferId id,
            List<Entry> entries,
            TransferStatus status,
            TransferType type,
            String txHash,
            TransferLink link
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));   // copy
        this.status = Objects.requireNonNull(status, "status");
        this.type = Objects.requireNonNull(type, "type");
        this.txHash = txHash;
        this.link = link;
        checkFields(this.type, this.txHash, this.link);
        checkRules(this.entries);
    }

    private static void checkFields(TransferType type, String txHash, TransferLink link) {
        if (txHash != null && txHash.isBlank()) {
            throw new IllegalArgumentException("txHash must not be blank");
        }

        boolean hashRequired = switch (type) {
            case DEPOSIT, UNIDENTIFIED_DEPOSIT, REORG_REVERSAL -> true;
            default -> false;
        };
        if (hashRequired && txHash == null) {
            throw new IllegalArgumentException("txHash is required for " + type);
        }

        switch (type) {
            case REORG_REVERSAL, MISTAKE_REVERSAL -> {
                if (link == null) {
                    throw new IllegalArgumentException("a reversal needs a link to the original: " + type);
                }
                if (link.kind() != LinkKind.REVERSES) {
                    throw new IllegalArgumentException("a reversal link must be REVERSES, got " + link.kind());
                }
            }
            default -> {
                if (link != null) {
                    throw new IllegalArgumentException("only a reversal may have a link, got " + link.kind() + " on " + type);
                }
            }
        }
    }

    private static void checkRules(List<Entry> entries) {
        if (entries.size() < MIN_ENTRIES)
            throw new IllegalArgumentException("a transfer needs at least 2 entries, got " + entries.size());
        if (entries.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("a transfer has at most " + MAX_ENTRIES + " entries, got " + entries.size());
        final Map<Currency, Money> net = new EnumMap<>(Currency.class);
        for (Entry e : entries) {
            Money signed = e.direction() == Direction.DEBIT ? e.amount() : e.amount().negate();
            net.merge(e.amount().currency(), signed, Money::plus);
        }
        net.forEach((c, diff) -> {
            if (!diff.isZero()) throw new IllegalArgumentException("debits != credits for " + c + ", off by " + diff);
        });
    }

    public TransferId id() {
        return id;
    }

    public List<Entry> entries() {
        return entries;
    }

    public TransferStatus status() {
        return status;
    }

    public TransferType type() {
        return type;
    }

    public Optional<String> txHash() {
        return Optional.ofNullable(txHash);
    }

    public Optional<TransferLink> link() {
        return Optional.ofNullable(link);
    }

    /** Same content: type, entries, tx hash and link. Tells a retried request from an id used for something else. */
    boolean sameAs(Transfer other) {
        Objects.requireNonNull(other, "other");
        return type == other.type
                && entries.equals(other.entries)
                && Objects.equals(txHash, other.txHash)
                && Objects.equals(link, other.link);
    }

    static Builder builder(TransferId id) {
        return new Builder(id);
    }

    static final class Builder {
        private final TransferId id;
        private final List<Entry> entries = new ArrayList<>();
        private TransferType type;
        private String txHash;
        private TransferLink link;

        private Builder(final TransferId id) {
            this.id = Objects.requireNonNull(id, "id");
        }

        Builder type(final TransferType type) {
            this.type = Objects.requireNonNull(type, "type");
            return this;
        }

        Builder txHash(final String txHash) {
            Objects.requireNonNull(txHash, "txHash");
            if (txHash.isBlank()) {
                throw new IllegalArgumentException("txHash must not be blank");
            }
            this.txHash = txHash;
            return this;
        }

        Builder link(final TransferLink link) {
            this.link = Objects.requireNonNull(link, "link");
            return this;
        }

        Builder debit(final AccountId a, final Money m) {
            return add(Entry.debit(a, m));
        }

        Builder credit(final AccountId a, final Money m) {
            return add(Entry.credit(a, m));
        }

        Builder add(final Entry e) {
            if (entries.size() == MAX_ENTRIES)
                throw new IllegalArgumentException("a transfer has at most " + MAX_ENTRIES + " entries");
            entries.add(Objects.requireNonNull(e, "entry"));
            return this;
        }

        Transfer post() {
            if (type == null)
                throw new IllegalStateException("a transfer needs a type");
            return new Transfer(
                    id,
                    entries,
                    TransferStatus.POSTED,
                    type,
                    txHash,
                    link
            );
        }
    }
}
