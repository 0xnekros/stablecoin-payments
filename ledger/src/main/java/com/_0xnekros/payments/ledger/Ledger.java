package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Application layer: load, ask the domain, save. Every if here is about flow (did the save
 * conflict? is this request already reserved?), never about money or status: those are
 * Account's and Available's.
 *
 * A posting goes through up to three steps, each its own commit:
 *   reserve  DECISION, FACT, CORRECTION: a hold on every account we owe that it debits
 *   post     the transfer; if it debits an account we owe, it needs its ACTIVE hold, of the same amount
 *   release  drops the hold; also how a reserved posting that never posts gets its money back
 * A posting that debits no account we owe is posted directly, with no hold: every RAISE (deposit,
 * top-up), and for now fee withdrawal, merchant credit and debt cover, until T9 guards company money.
 * A FACT or CORRECTION that debits no account we owe (e.g. a reorg of a custody top-up) is posted the
 * same way: no hold, no version bump. It can still lower company money, so T9 must cover it.
 */
final class Ledger {

    private static final int MAX_RETRIES = 3;

    /** The account a transfer needs a hold on, as loaded, and how much. */
    private record ToHold(Accounts.Loaded loaded, Money amount) {
    }

    private final Accounts accounts;
    private final Transfers transfers;
    private final Treasury treasury;

    Ledger(Accounts accounts, Transfers transfers, Treasury treasury) {
        this.accounts = Objects.requireNonNull(accounts, "accounts");
        this.transfers = Objects.requireNonNull(transfers, "transfers");
        this.treasury = Objects.requireNonNull(treasury, "treasury");
    }

    void open(Account account) {
        accounts.open(account);
    }

    void open(CompanyMoney companyMoney) {
        throw new UnsupportedOperationException("T9");
    }

    /**
     * Step 1. Retries on StaleVersionException (load, decide, save again), at most 3 times.
     * Same transfer id, account and amount as an existing ACTIVE hold: returns that hold, writes nothing.
     * Same transfer id with another account or amount: Refused.
     * A RAISE posting: IllegalArgumentException (nothing to reserve, post it).
     */
    Reservation reserve(TransferId id, Posting posting) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(posting, "posting");
        Transfer transfer = posting.toTransfer(id);
        return retrying(() -> tryReserve(transfer));
    }

    /** Runs a whole attempt again when its save finds a stale version, at most MAX_RETRIES times. */
    private static <T> T retrying(Supplier<T> attempt) {
        for (int retries = 0; ; retries++) {
            try {
                return attempt.get();
            } catch (StaleVersionException e) {
                if (retries == MAX_RETRIES) {
                    throw e;
                }
            }
        }
    }

    /** One attempt: load, decide, save. A retry repeats all of it, so it decides from fresh data. */
    private Reservation tryReserve(Transfer transfer) {
        ToHold toHold = toHold(transfer).orElseThrow(() ->
            new IllegalArgumentException("Nothing to reserve for " + transfer.type().value() + ", post it"));
        Account account = toHold.loaded().account();

        Optional<Hold> existing = accounts.hold(transfer.id());
        if (existing.isPresent()) {
            return existing.get().equals(Hold.active(transfer.id(), account.id(), toHold.amount()))
                ? new Reservation.Reserved(existing.get())
                : new Reservation.Refused(
                    "Transfer id already used by another or a released hold: " + transfer.id().value()
                );
        }

        // Holds before transfers: the other way round, a payout posted and released in between is in neither.
        List<Hold> holds = accounts.activeHolds(account.id());
        Money available = Available.of(account, holds, transfers.all());

        Reservation reservation = account.reserve(transfer.id(), transfer.type(), toHold.amount(), available);
        if (reservation instanceof Reservation.Reserved reserved) {
            save(transfer.type(), toHold.loaded(), reserved.hold());
        }
        return reservation;
    }

    private void save(TransferType type, Accounts.Loaded loaded, Hold hold) {
        switch (type.group()) {
            case DECISION -> accounts.saveWithHold(loaded.account(), loaded.version(), hold);
            case FACT, CORRECTION -> accounts.bumpWithHold(loaded.account().id(), hold);
            case RAISE -> throw new IllegalArgumentException("Nothing to reserve for a raise: " + type.value());
        }
    }

    /** The account we owe that this transfer debits, as loaded now. Empty: the transfer needs no hold. */
    private Optional<ToHold> toHold(Transfer transfer) {
        List<ToHold> found = transfer.entries().stream()
            .filter(entry -> entry.direction() == Direction.DEBIT)
            .map(Entry::account)
            .distinct()
            .map(accounts::load)
            .flatMap(loaded -> loaded.account().amountToHold(transfer).stream()
                .map(amount -> new ToHold(loaded, amount)))
            .toList();
        if (found.size() > 1) {
            // Holds are keyed by transfer id: one per transfer. No flow debits two today.
            throw new IllegalStateException("Transfer debits more than one account we owe: " + transfer.id().value());
        }
        return found.stream().findFirst();
    }

    /**
     * Step 2. If the transfer debits an account we owe, a missing, released or mismatched hold:
     * IllegalStateException. So is reversing the same transfer twice.
     * Same id and same transfer as one already posted: returns that one, writes nothing.
     * Same id with another transfer: IllegalStateException.
     */
    Transfer post(TransferId id, Posting posting) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(posting, "posting");
        Transfer transfer = posting.toTransfer(id);
        Optional<Transfer> posted = alreadyPosted(transfer);
        if (posted.isPresent()) {
            return posted.get();
        }
        toHold(transfer).ifPresent(toHold -> requireActiveHold(id, toHold));
        transfers.append(transfer);
        return transfer;
    }

    /** What an earlier attempt of this same request posted. The id used for another transfer: IllegalStateException. */
    private Optional<Transfer> alreadyPosted(Transfer transfer) {
        Optional<Transfer> posted = transfers.find(transfer.id());
        if (posted.isPresent() && !posted.get().sameAs(transfer)) {
            throw new IllegalStateException("Transfer id already used by another transfer: " + transfer.id().value());
        }
        return posted;
    }

    private void requireActiveHold(TransferId id, ToHold toHold) {
        Hold expected = Hold.active(id, toHold.loaded().account().id(), toHold.amount());
        Optional<Hold> actual = accounts.hold(id);
        if (!actual.equals(Optional.of(expected))) {
            throw new IllegalStateException("Can't post without its hold: expected " + expected
                + ", got " + actual.map(Hold::toString).orElse("none"));
        }
    }

    /** Step 3. Twice, or with no hold: nothing happens. */
    void release(TransferId id) {
        Objects.requireNonNull(id, "id");
        accounts.release(id);
    }

    /**
     * All steps the posting needs. A refusal: IllegalStateException with the reason.
     * Safe to retry with the same id: once posted, it only finishes the release and returns what was posted.
     */
    Transfer run(TransferId id, Posting posting) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(posting, "posting");
        Transfer wanted = posting.toTransfer(id);
        Optional<Transfer> posted = alreadyPosted(wanted);
        if (posted.isPresent()) {
            release(id);   // the earlier attempt may have stopped before it
            return posted.get();
        }
        if (toHold(wanted).isEmpty()) {
            return post(id, posting);
        }
        if (reserve(id, posting) instanceof Reservation.Refused refused) {
            throw new IllegalStateException(refused.reason());
        }

        Transfer transfer;
        try {
            transfer = post(id, posting);
        } catch (IllegalStateException e) {
            // Only a duplicate link (a deposit reversed twice) is refused for certain: this transfer will
            // never post, so its hold must not stay. Otherwise the id was posted, or its hold released, in
            // the meantime: releasing changes nothing. Any other exception keeps the hold: we can't tell
            // whether the transfer was posted.
            release(id);
            throw e;
        }
        release(id);
        return transfer;
    }

    Money balance(AccountId id) {
        return Available.balance(accounts.load(id).account(), transfers.all());
    }

    Money available(AccountId id) {
        Account account = accounts.load(id).account();
        List<Hold> holds = accounts.activeHolds(id);   // before transfers, as in tryReserve
        return Available.of(account, holds, transfers.all());
    }

    Money companyMoney(Currency currency) {
        throw new UnsupportedOperationException("T9");
    }

    /** Reads holds before transfers. */
    Money companyAvailable(Currency currency) {
        throw new UnsupportedOperationException("T9");
    }

    AccountStatus status(AccountId id) {
        return accounts.load(id).account().status();
    }

    /** OPEN -> CLOSING, else IllegalStateException. Retries on StaleVersionException. */
    void startClosing(AccountId id) {
        retrying(() -> {
            Accounts.Loaded loaded = accounts.load(id);
            loaded.account().startClosing();
            accounts.save(loaded.account(), loaded.version());
            return null;
        });
    }

    /**
     * CLOSING -> CLOSED with balance 0 and no hold counting, else IllegalStateException.
     * Retries on StaleVersionException: a hold that landed before the save must be seen.
     */
    void finishClosing(AccountId id) {
        retrying(() -> {
            Accounts.Loaded loaded = accounts.load(id);
            Account account = loaded.account();
            List<Hold> holds = accounts.activeHolds(id);   // before transfers, as in tryReserve
            List<Transfer> posted = transfers.all();
            account.finishClosing(
                Available.balance(account, posted),
                Available.holdsCounting(account, holds, posted)
            );
            accounts.save(account, loaded.version());
            return null;
        });
    }
}
