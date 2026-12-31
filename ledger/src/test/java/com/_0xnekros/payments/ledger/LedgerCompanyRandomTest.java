package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Random steps over custody, K, N, M and unidentified, with holds left open across steps, and races.
 * Each test runs the same steps for a seed and asserts one property, so one property failing
 * early never hides another.
 */
class LedgerCompanyRandomTest {

    private static final int STEPS = 200;
    private static final int MAX_SUBSET = 4;

    static LongStream seeds() {
        return LongStream.rangeClosed(1, 100);
    }

    private enum Property {
        COMPANY_MONEY_IS_THE_ORACLES, REFUSED_CHANGES_NOTHING, POST_NEVER_LOWERS_AVAILABLE,
        RELEASE_RESTORES_AVAILABLE, GUARD_HOLDS_FOR_EVERY_OUTCOME, OUTCOMES_ARE_EXPECTED
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void company_money_is_custody_minus_what_we_owe(long seed) {
        new Run(seed, Property.COMPANY_MONEY_IS_THE_ORACLES).run();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void a_refusal_changes_nothing(long seed) {
        new Run(seed, Property.REFUSED_CHANGES_NOTHING).run();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void posting_a_company_hold_never_lowers_available(long seed) {
        new Run(seed, Property.POST_NEVER_LOWERS_AVAILABLE).run();
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void releasing_right_after_the_reserve_restores_available(long seed) {
        new Run(seed, Property.RELEASE_RESTORES_AVAILABLE).run();
    }

    /** The core of T9 (property 5; the breaks marked (P) should turn it red). */
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void an_allowed_spend_is_covered_whichever_pending_transfers_post(long seed) {
        new Run(seed, Property.GUARD_HOLDS_FOR_EVERY_OUTCOME).run();
    }

    /** No refusal or exception without a known cause, so the other properties can't pass by swallowing one. */
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void nothing_fails_without_a_reason(long seed) {
        new Run(seed, Property.OUTCOMES_ARE_EXPECTED).run();
    }

    /** A reserved transfer: which money it had to set aside, and what it would take to undo it. */
    private static final class Pending {
        final TransferId id;
        final Posting posting;
        final Transfer transfer;
        final boolean companyHold;      // by the rule: spends, or credits an owed account
        final Money availableBefore;    // just before its reserve
        final long writesAfter;         // the write counter just after its reserve
        final boolean raced;
        boolean posted;

        Pending(Transfer transfer, Posting posting, boolean companyHold, Money availableBefore, long writesAfter,
                boolean raced) {
            this.id = transfer.id();
            this.posting = posting;
            this.transfer = transfer;
            this.companyHold = companyHold;
            this.availableBefore = availableBefore;
            this.writesAfter = writesAfter;
            this.raced = raced;
        }
    }

    /** Everything a refusal must leave as it was. */
    private record State(Map<AccountId, Money> balances, Map<AccountId, List<Hold>> holds,
                         Map<AccountId, Long> versions, List<CompanyHold> companyHolds, long companyVersion) {
    }

    private static final class Run {
        final long seed;
        final Property property;
        final Random random;
        final TestLedger t = new TestLedger();
        final TestAccounts a = t.a;
        final List<Account> owed = List.of(a.k, a.n, a.m, a.unidentified);
        final List<Account> merchants = List.of(a.k, a.n, a.m);
        final Set<AccountId> owedIds = owed.stream().map(Account::id).collect(Collectors.toSet());
        final List<Pending> open = new ArrayList<>();
        final Set<TransferId> reversed = new HashSet<>();
        final List<String> log = new ArrayList<>();
        long writes;
        int hashes;
        State afterRace;    // set when a competing decision ran inside the current step

        Run(long seed, Property property) {
            this.seed = seed;
            this.property = property;
            this.random = new Random(seed);
        }

        void run() {
            try {
                t.run(t.topUp("100"));
                assertEquals(usdc("100"), t.companyMoney());
                for (int i = 0; i < STEPS; i++) {
                    log.add("#" + i);
                    step();
                    check(Property.COMPANY_MONEY_IS_THE_ORACLES, () ->
                        assertEquals(Oracle.companyMoney(Currency.USDC, a.all(), t.transfers.all()), t.companyMoney()));
                }
            } catch (AssertionError | RuntimeException e) {
                throw new AssertionError("seed " + seed + ": " + e + "\n" + String.join("\n", log), e);
            }
        }

        void check(Property which, Runnable assertion) {
            if (which == property) {
                assertion.run();
            }
        }

        void step() {
            int dice = random.nextInt(100);
            if (dice < 45) {
                reserve(posting(), random.nextInt(5) == 0);
            } else if (dice < 62) {
                run(posting(), random.nextInt(5) == 0);
            } else if (dice < 80) {
                pick(p -> !p.posted).ifPresent(this::post);
            } else {
                pick(p -> true).ifPresent(this::release);
            }
        }

        Optional<Pending> pick(Predicate<Pending> which) {
            // The newest one half of the time, so that a release often comes right after its reserve.
            List<Pending> found = open.stream().filter(which).toList();
            if (found.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(random.nextBoolean() ? found.getLast() : found.get(random.nextInt(found.size())));
        }

        // ---- the steps ----

        void reserve(Posting posting, boolean race) {
            Transfer transfer = posting.toTransfer(TransferId.newId());
            if (transfer.type().group() == TransferGroup.RAISE) {
                run(posting, false);   // nothing to reserve, posted directly
                return;
            }
            log("reserve", transfer);
            Money before = property == Property.RELEASE_RESTORES_AVAILABLE ? t.companyAvailable() : null;
            State state = state();
            boolean raced = race && prepareRace(transfer);
            Reservation reservation;
            try {
                reservation = t.ledger.reserve(transfer.id(), posting);
            } catch (IllegalArgumentException e) {
                log.add("   nothing to reserve");
                check(Property.OUTCOMES_ARE_EXPECTED, () -> assertFalse(needsAnyHold(transfer), "had to reserve: " + e));
                return;
            } finally {
                clearRace();
            }
            raced = raced && afterRace != null;
            if (reservation instanceof Reservation.Refused refused) {
                refused(transfer, refused.reason(), state);
                return;
            }
            check(Property.OUTCOMES_ARE_EXPECTED, () -> assertTrue(needsAnyHold(transfer), "had nothing to reserve"));
            allowed(transfer);
            writes++;
            open.add(new Pending(transfer, posting, needsCompanyHold(transfer), before, writes, raced));
        }

        void run(Posting posting, boolean race) {
            Transfer transfer = posting.toTransfer(TransferId.newId());
            log("run", transfer);
            State state = state();
            if (race) {
                prepareRace(transfer);
            }
            boolean twice = isReversedTwice(transfer);
            try {
                t.ledger.run(transfer.id(), posting);
            } catch (IllegalStateException e) {
                if (twice) {
                    log.add("   already reversed");
                    writes++;   // its holds were written and released: versions may have changed
                } else {
                    refused(transfer, e.getMessage(), state);
                }
                return;
            } finally {
                clearRace();
            }
            check(Property.OUTCOMES_ARE_EXPECTED, () -> assertFalse(twice, "reversed twice"));
            allowed(transfer);
            markPosted(transfer);
        }

        void post(Pending p) {
            log("post", p.transfer);
            boolean measure = p.companyHold && property == Property.POST_NEVER_LOWERS_AVAILABLE;
            Money before = measure ? t.companyAvailable() : null;
            boolean twice = isReversedTwice(p.transfer);
            try {
                t.ledger.post(p.id, p.posting);
            } catch (IllegalStateException e) {
                log.add("   refused: " + e.getMessage());
                check(Property.OUTCOMES_ARE_EXPECTED, () -> assertTrue(twice, "a held transfer must post: " + e));
                t.ledger.release(p.id);   // it will never post
                open.remove(p);
                writes++;
                return;
            }
            check(Property.OUTCOMES_ARE_EXPECTED, () -> assertFalse(twice, "reversed twice"));
            if (measure) {
                Money after = t.companyAvailable();
                assertTrue(after.greaterThanOrEqual(before), "available went from " + before + " to " + after);
            }
            p.posted = true;
            markPosted(p.transfer);
        }

        void release(Pending p) {
            log("release", p.transfer);
            t.ledger.release(p.id);
            open.remove(p);
            if (!p.posted && !p.raced && p.writesAfter == writes) {
                check(Property.RELEASE_RESTORES_AVAILABLE, () ->
                    assertEquals(p.availableBefore, t.companyAvailable(), "nothing else was written in between"));
            }
            writes++;
        }

        void markPosted(Transfer transfer) {
            writes++;
            transfer.link().ifPresent(link -> reversed.add(link.to()));
        }

        // ---- races: a second decision right before the next checked save ----

        /** False if the transfer's save isn't checked, so nothing can land before it. */
        boolean prepareRace(Transfer transfer) {
            if (transfer.type().group() != TransferGroup.DECISION) {
                return false;
            }
            Posting second = decision();
            boolean merchantSave = debitsOwed(transfer) && (!creditsOwed(transfer) || random.nextBoolean());
            Runnable competing = () -> {
                afterRace = state();   // so a refusal of the second one is compared with this
                reserveCompeting(second);
                afterRace = state();   // and a refusal of the first one with this
            };
            if (merchantSave) {
                t.accounts.beforeNextCheckedSave(competing);
            } else {
                t.treasury.beforeNextCheckedSave(competing);
            }
            return true;
        }

        void clearRace() {
            t.accounts.beforeNextCheckedSave(null);
            t.treasury.beforeNextCheckedSave(null);
        }

        void reserveCompeting(Posting posting) {
            Transfer transfer = posting.toTransfer(TransferId.newId());
            log("   competing reserve", transfer);
            Reservation reservation = t.ledger.reserve(transfer.id(), posting);
            if (reservation instanceof Reservation.Refused refused) {
                refused(transfer, refused.reason(), afterRace);
                return;
            }
            allowed(transfer);
            writes++;
            open.add(new Pending(transfer, posting, needsCompanyHold(transfer), null, writes, true));
        }

        // ---- the properties ----

        void refused(Transfer transfer, String reason, State before) {
            log.add("   refused: " + reason);
            State expected = afterRace == null ? before : afterRace;
            check(Property.REFUSED_CHANGES_NOTHING, () -> assertEquals(expected, state()));
            check(Property.OUTCOMES_ARE_EXPECTED, () -> assertEquals(TransferGroup.DECISION, transfer.type().group(),
                "only a decision may be refused"));
        }

        /** Called right after the decision, with the transfer itself held or already posted. */
        void allowed(Transfer transfer) {
            check(Property.GUARD_HOLDS_FOR_EVERY_OUTCOME, () -> {
                if (transfer.type().group() != TransferGroup.DECISION || !spend(transfer).isPositive()) {
                    return;
                }
                List<Pending> pending = open.stream().filter(p -> p.companyHold && !p.posted).toList();
                if (pending.size() > MAX_SUBSET) {
                    return;
                }
                for (int subset = 0; subset < 1 << pending.size(); subset++) {
                    List<Transfer> posted = new ArrayList<>(postedBefore(transfer));
                    for (int i = 0; i < pending.size(); i++) {
                        if ((subset & 1 << i) != 0) {
                            posted.add(pending.get(i).transfer);
                        }
                    }
                    posted.add(transfer);
                    Money left = Oracle.companyMoney(Currency.USDC, a.all(), posted);
                    assertFalse(left.isNegative(), "company money " + left + " if these post: "
                        + posted.subList(posted.size() - 1 - Integer.bitCount(subset), posted.size()).stream()
                            .map(this::show).toList());
                }
            });
        }

        // ---- the rules again, from the definitions, on top of the oracle ----

        List<Transfer> postedBefore(Transfer transfer) {
            return t.transfers.all().stream().filter(p -> !p.id().equals(transfer.id())).toList();
        }

        /** Posted entries and the lowering legs of the open company holds, without this transfer. */
        List<Entry> view(Transfer transfer) {
            List<Entry> entries = new ArrayList<>();
            postedBefore(transfer).forEach(p -> entries.addAll(p.entries()));
            open.stream().filter(p -> p.companyHold && !p.posted && !p.id.equals(transfer.id()))
                .flatMap(p -> p.transfer.entries().stream())
                .filter(e -> e.direction() == Direction.CREDIT && affectsCompanyMoney(e))
                .forEach(entries::add);
            return entries;
        }

        Money spend(Transfer transfer) {
            List<Entry> without = view(transfer);
            List<Entry> with = new ArrayList<>(without);
            with.addAll(transfer.entries());
            return Oracle.fromEntries(Currency.USDC, a.all(), without)
                .minus(Oracle.fromEntries(Currency.USDC, a.all(), with));
        }

        boolean affectsCompanyMoney(Entry e) {
            return e.account().equals(a.custody.id()) || owedIds.contains(e.account());
        }

        boolean creditsOwed(Transfer transfer) {
            return transfer.entries().stream()
                .anyMatch(e -> e.direction() == Direction.CREDIT && owedIds.contains(e.account()));
        }

        boolean debitsOwed(Transfer transfer) {
            return transfer.entries().stream()
                .anyMatch(e -> e.direction() == Direction.DEBIT && owedIds.contains(e.account()));
        }

        boolean needsCompanyHold(Transfer transfer) {
            return creditsOwed(transfer) || spend(transfer).isPositive();
        }

        boolean needsAnyHold(Transfer transfer) {
            return debitsOwed(transfer) || needsCompanyHold(transfer);
        }

        boolean isReversedTwice(Transfer transfer) {
            return transfer.link().map(link -> reversed.contains(link.to())).orElse(false);
        }

        // ---- random postings ----

        String amount() {
            return String.valueOf(10 * (1 + random.nextInt(8)));
        }

        <T> T one(List<T> from) {
            return from.get(random.nextInt(from.size()));
        }

        Posting posting() {
            int dice = random.nextInt(100);
            if (dice < 5) return t.topUp(amount());
            if (dice < 20) return deposit();
            if (dice < 38) return reversal();
            return decision();
        }

        Posting deposit() {
            String txHash = "0x" + ++hashes;
            Money gross = usdc(amount());
            Account to = one(owed);
            return to == a.unidentified
                ? new UnidentifiedDeposit(a.custody, to, gross, txHash)
                : new Deposit(a.custody, to, a.fees, gross, usdc("0"), txHash);
        }

        /** Aimed at merchants in debt: only there do the clamp and a hold's legs make a difference. */
        Posting decision() {
            Account merchant = one(merchants);
            Account poorest = merchants.stream()
                .min((x, y) -> Long.compare(t.balance(x).minor(), t.balance(y).minor())).orElseThrow();
            Account receiver = random.nextBoolean() ? poorest : one(merchants);
            return switch (random.nextInt(7)) {
                case 0 -> t.payout(merchant, amount());
                case 1 -> t.withdrawal(amount());
                case 2 -> t.credit(receiver, amount());
                case 3, 4 -> cover(receiver);
                case 5 -> receiver == merchant
                    ? cover(receiver)
                    : t.transfer(merchant, receiver, amount());
                default -> new UnidentifiedAssignment(a.unidentified, receiver, usdc(amount()));
            };
        }

        /** Often exactly the debt, so that it spends 0. */
        Posting cover(Account merchant) {
            Money balance = t.balance(merchant);
            return balance.isNegative() && random.nextInt(4) != 0
                ? new DebtCover(merchant, a.creditsExpense, balance.negate())
                : t.cover(merchant, amount());
        }

        /** Of a recent transfer. Now and then of one already reversed: that must fail at the post. */
        Posting reversal() {
            List<Transfer> originals = t.transfers.all().stream()
                .filter(p -> p.link().isEmpty())
                .filter(p -> !reversed.contains(p.id()) || random.nextInt(20) == 0)
                .toList();
            if (originals.isEmpty()) {
                return deposit();
            }
            Transfer original = one(originals.subList(Math.max(0, originals.size() - 12), originals.size()));
            return original.txHash().isPresent() && random.nextInt(4) != 0
                ? TestLedger.reorg(original)
                : TestLedger.mistake(original);
        }

        // ---- state and log ----

        State state() {
            Set<Account> accounts = Set.copyOf(a.all());
            return new State(
                byId(accounts, t::balance),
                byId(accounts, x -> t.accounts.activeHolds(x.id())),
                byId(accounts, x -> t.accounts.version(x.id())),
                t.treasury.activeHolds(Currency.USDC),
                t.treasuryVersion());
        }

        <V> Map<AccountId, V> byId(Set<Account> accounts, Function<Account, V> value) {
            return accounts.stream().collect(Collectors.toMap(Account::id, value));
        }

        void log(String step, Transfer transfer) {
            if (!step.startsWith(" ")) {
                afterRace = null;
            }
            log.add(step + " " + show(transfer));
        }

        String show(Transfer transfer) {
            return transfer.type().value() + " " + Stream.concat(
                Stream.of(transfer.id().value().toString().substring(0, 4)),
                transfer.entries().stream().map(a::show)).collect(Collectors.joining(", "));
        }
    }
}
