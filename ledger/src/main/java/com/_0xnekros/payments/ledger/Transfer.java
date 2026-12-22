package com._0xnekros.payments.ledger;

import java.util.*;

public final class Transfer {

    public static final int MIN_ENTRIES = 2;
    public static final int MAX_ENTRIES = 10;

    private final TransferId id;
    private final List<Entry> entries;
    private final TransferStatus status;
    private final TransferType type;
    private final Optional<String> txHash;
    private final Optional<TransferLink> link;

    private Transfer(
            TransferId id,
            List<Entry> entries,
            TransferStatus status,
            TransferType type,
            Optional<String> txHash,
            Optional<TransferLink> link
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.entries = List.copyOf(Objects.requireNonNull(entries, "entries"));   // copy
        this.status = Objects.requireNonNull(status, "status");
        this.type = Objects.requireNonNull(type, "type");
        this.txHash = Objects.requireNonNull(txHash, "txHash");
        this.link = Objects.requireNonNull(link, "link");
        checkRules(this.entries);
    }

    private static void checkRules(List<Entry> entries) {
        final List<Entry> copy = List.copyOf(Objects.requireNonNull(entries, "entries"));
        if (copy.size() < MIN_ENTRIES)
            throw new IllegalArgumentException("a transfer needs at least 2 entries, got " + copy.size());
        if (copy.size() > MAX_ENTRIES)
            throw new IllegalArgumentException("a transfer has at most " + MAX_ENTRIES + " entries, got " + copy.size());
        final Map<Currency, Money> net = new EnumMap<>(Currency.class);
        for (Entry e : copy) {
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
        return txHash;
    }

    public Optional<TransferLink> link() {
        return link;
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
            this.txHash = Objects.requireNonNull(txHash, "txHash");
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
                    Optional.ofNullable(txHash),
                    Optional.ofNullable(link)
            );
        }
    }
}
