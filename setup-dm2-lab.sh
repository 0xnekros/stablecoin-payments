#!/usr/bin/env bash
# DM2-lab, code half (T7-T10). Run from the root of stablecoin-payments:  bash setup-dm2-lab.sh
#
# Adds test files to ledger/src/test/java/com/_0xnekros/payments/ledger. Touches nothing else:
# no main sources, none of your existing tests, no build files.
#   given  (rewritten on every run):  Dm2, VersionedStore, AppendOnlyLog, Steps and the five *Test files
#   yours  (created once, never overwritten):  Dm2Support, MyPostingCases
# Commit before re-running it.
set -euo pipefail

DIR=ledger/src/test/java/com/_0xnekros/payments/ledger
if [ ! -f ledger/build.gradle.kts ] || [ ! -d "$DIR" ]; then
  echo "run this from the root of stablecoin-payments (no $DIR here)" >&2
  exit 1
fi

given() {   # given <file>: always (re)written
  cat > "$DIR/$1"
  echo "  given  $1"
}

yours() {   # yours <file>: written only if absent
  if [ -e "$DIR/$1" ]; then
    cat > /dev/null
    echo "  kept   $1 (yours, already there)"
  else
    cat > "$DIR/$1"
    echo "  yours  $1"
  fi
}

echo "DM2-lab: $DIR"
given Dm2.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

/**
 * DM2-lab, given. The words the DM2-lab tests speak. Your main code doesn't have to use them:
 * Dm2Support translates. Re-running the setup script rewrites this file.
 */
final class Dm2 {

    private Dm2() {
    }

    /**
     * The four groups from T3 (17 Dec). Map your own group to these in Dm2Support.group.
     *   DECISION    we choose, so we can refuse: guarded
     *   FACT        an outside fact (a reorg): always posts, even below 0, and raises an alert
     *   CORRECTION  fixes our own mistake: always posts, even below 0, and raises an alert
     *   RAISE       only raises balances: always posts
     */
    enum Group { DECISION, FACT, CORRECTION, RAISE }

    /** Why a transfer is reversed (T6, 21 Dec). */
    enum Reason { REORG, MISTAKE }

    /** What one load + decide produced. Nothing is saved yet in either case. */
    sealed interface Decision permits Refused, Staged {
    }

    /** The decision said no: not enough money, or the status doesn't allow it. */
    record Refused(String reason) implements Decision {
    }

    /**
     * The decision said yes, from what was loaded.
     * transferId = the id the transfer will get when it's posted.
     * handle     = whatever your save / post / release need (loaded versions, the hold, the transfer).
     */
    record Staged(TransferId transferId, Object handle) implements Decision {
    }

    /**
     * save() found that something the decision read has changed since it was loaded.
     * A conflict, not a refusal: load and decide again, and the answer may be yes or no.
     */
    static final class StaleVersion extends RuntimeException {
        StaleVersion(String message) {
            super(message);
        }
    }
}
DM2_EOF
given VersionedStore.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * DM2-lab, given plumbing. One row per key and a version per row, like a table with a version column:
 *
 *   load(k)          SELECT value, version FROM rows WHERE key = ?
 *   save(k, v, 7)    UPDATE rows SET value = ?, version = 8 WHERE key = ? AND version = 7
 *                    0 rows updated -> StaleVersion
 *
 * load() returns a COPY, made with the function you pass in. Two loads must give two separate
 * objects, or the second decision sees the first one's changes and the race can't happen.
 * (A Java variable holds a reference: DM1-lab T3, the 3 -> 4 -> 5 entries run.)
 * If your value is immutable, pass UnaryOperator.identity().
 *
 * Not thread-safe: the DM2-lab races are two loads, then two saves, in one thread. Real
 * parallel runs come in step 5. Re-running the setup script rewrites this file.
 */
final class VersionedStore<K, V> {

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
            throw new Dm2.StaleVersion(key + ": loaded version " + expectedVersion + ", now " + row.version());
        }
        rows.put(key, new Row<>(copy.apply(value), expectedVersion + 1));
    }

    long version(K key) {
        return load(key).version();
    }
}
DM2_EOF
given AppendOnlyLog.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * DM2-lab, given plumbing. A table you only INSERT into, with UNIQUE constraints.
 *
 *   new AppendOnlyLog<Transfer>(Transfer::id, t -> ...)   each function is one UNIQUE column
 *
 * A key function may return null: no value, never a duplicate (like NULL in a UNIQUE column).
 * A row whose key is already taken is refused with IllegalStateException("duplicate key ..."),
 * and nothing is added. Re-running the setup script rewrites this file.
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
DM2_EOF
given Steps.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * DM2-lab, given. The happy path of any posting, built only from your four steps in Dm2Support:
 * decide -> save -> post -> release. Tests use it to set the scene; the race tests call the steps
 * one by one instead. Re-running the setup script rewrites this file.
 */
final class Steps {

    private Steps() {
    }

    /** All four steps. Throws if the decision refuses. Returns the posted transfer. */
    static Transfer run(Dm2Support s, Object posting) {
        Dm2.Decision d = s.decide(posting);
        if (d instanceof Dm2.Refused r) {
            throw new IllegalStateException("refused: " + r.reason());
        }
        Dm2.Staged st = (Dm2.Staged) d;
        s.save(st);
        s.post(st);
        s.release(st);
        return s.transfer(st.transferId());
    }

    /** Like run, but on StaleVersion it loads and decides again, at most 3 times. */
    static Transfer runRetrying(Dm2Support s, Object posting) {
        for (int attempt = 1; ; attempt++) {
            try {
                return run(s, posting);
            } catch (Dm2.StaleVersion e) {
                if (attempt == 3) {
                    throw e;
                }
            }
        }
    }

    static Dm2.Staged staged(Dm2.Decision d) {
        return assertInstanceOf(Dm2.Staged.class, d, "expected a yes from the decision, got " + d);
    }

    static Dm2.Refused refused(Dm2.Decision d) {
        return assertInstanceOf(Dm2.Refused.class, d, "expected a refusal, got " + d);
    }
}
DM2_EOF
given PostingRulesTest.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * DM2-lab T7, given: posting rules with exact-entries tests (check E from T2, 16 Dec).
 * Re-running the setup script rewrites this file; your own cases go in MyPostingCases.
 *
 * Accounts are named as in the Dm2Support chart. The expected entries were written by hand from
 * the T1 gap table (16 Dec), not from any code.
 */
class PostingRulesTest {

    /** One flow, one event: the posting to build, the groups it may have, the exact entries. */
    record Case(String name, Function<Dm2Support, Object> posting, Set<Dm2.Group> groups, List<Line> expected) {
    }

    /** One expected entry, with the account by name. */
    record Line(String account, Direction side, Money amount) {
        @Override
        public String toString() {
            return (side == Direction.DEBIT ? "D " : "C ") + account + " " + amount;
        }
    }

    static Line D(String account, String amount) {
        return new Line(account, Direction.DEBIT, usdc(amount));
    }

    static Line C(String account, String amount) {
        return new Line(account, Direction.CREDIT, usdc(amount));
    }

    static final Set<Dm2.Group> DECISION = EnumSet.of(Dm2.Group.DECISION);

    static Case of(String name, Function<Dm2Support, Object> posting, Set<Dm2.Group> groups, Line... expected) {
        return new Case(name, posting, groups, List.of(expected));
    }

    /** Posts the original through your rule first, so a reversal has something to reverse. */
    static Function<Dm2Support, Object> reversalOf(Function<Dm2Support, Object> original, Dm2.Reason reason) {
        return s -> s.reversal(s.toTransfer(original.apply(s), TransferId.newId()), reason);
    }

    static final Function<Dm2Support, Object> DEPOSIT_M = s -> s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1");
    static final Function<Dm2Support, Object> CREDIT_N = s -> s.merchantCredit("N", usdc("3.00"));

    static final List<Case> GIVEN = List.of(
        // deposit: decided "fact/raise" in T6 (21 Dec); either group passes here
        of("deposit, fee taken out", DEPOSIT_M, EnumSet.of(Dm2.Group.FACT, Dm2.Group.RAISE),
            D("custody", "100.00"), C("M", "99.00"), C("fees", "1.00")),
        of("deposit, no fee", s -> s.deposit("M", usdc("40.00"), usdc("0"), "0xa2"),
            EnumSet.of(Dm2.Group.FACT, Dm2.Group.RAISE),
            D("custody", "40.00"), C("M", "40.00")),
        of("unidentified deposit", s -> s.unidentifiedDeposit(usdc("12.00"), "0xa3"),
            EnumSet.of(Dm2.Group.FACT, Dm2.Group.RAISE),
            D("custody", "12.00"), C("unidentified", "12.00")),
        of("our money into custody", s -> s.ownMoneyIn(usdc("50.00")), EnumSet.of(Dm2.Group.RAISE),
            D("custody", "50.00"), C("company_wallet", "50.00")),
        of("payout, fee on top", s -> s.payout("M", usdc("30.00"), usdc("0.50")), DECISION,
            D("M", "30.50"), C("custody", "30.00"), C("fees", "0.50")),
        of("payout, no fee", s -> s.payout("M", usdc("30.00"), usdc("0")), DECISION,
            D("M", "30.00"), C("custody", "30.00")),
        of("transfer M to N", s -> s.transfer("M", "N", usdc("20.00")), DECISION,
            D("M", "20.00"), C("N", "20.00")),
        of("monthly fee", s -> s.monthlyFee("M", usdc("5.00")), DECISION,
            D("M", "5.00"), C("fees", "5.00")),
        of("assign unidentified to N", s -> s.assignUnidentified("N", usdc("12.00")), DECISION,
            D("unidentified", "12.00"), C("N", "12.00")),
        of("fee withdrawal to our wallet", s -> s.feeWithdrawal(usdc("1.00")), DECISION,
            D("company_wallet", "1.00"), C("custody", "1.00")),
        of("merchant credit", CREDIT_N, DECISION,
            D("credits_expense", "3.00"), C("N", "3.00")),
        // if you'd book a covered debt somewhere else than credits_expense, change this line, and say why
        of("cover a merchant's debt", s -> s.coverDebt("M", usdc("50.50")), DECISION,
            D("credits_expense", "50.50"), C("M", "50.50")),
        of("reversal after a reorg", reversalOf(DEPOSIT_M, Dm2.Reason.REORG), EnumSet.of(Dm2.Group.FACT),
            C("custody", "100.00"), D("M", "99.00"), D("fees", "1.00")),
        of("reversal of our mistake", reversalOf(CREDIT_N, Dm2.Reason.MISTAKE), EnumSet.of(Dm2.Group.CORRECTION),
            C("credits_expense", "3.00"), D("N", "3.00"))
    );

    static List<Case> allCases() {
        List<Case> all = new ArrayList<>(GIVEN);
        all.addAll(MyPostingCases.EXTRA);
        return all;
    }

    /** Lines of a real transfer, accounts translated back to chart names, as a count per line. */
    static Map<Line, Long> lines(Dm2Support s, Transfer t) {
        Map<AccountId, String> names = new HashMap<>();
        for (String n : List.of("custody", "M", "N", "unidentified", "fees", "company_wallet", "credits_expense")) {
            names.put(s.id(n), n);
        }
        return t.entries().stream()
            .map(e -> new Line(names.getOrDefault(e.account(), "?" + e.account().value()), e.direction(), e.amount()))
            .collect(Collectors.groupingBy(l -> l, LinkedHashMap::new, Collectors.counting()));
    }

    static Map<Line, Long> counted(List<Line> lines) {
        return lines.stream().collect(Collectors.groupingBy(l -> l, LinkedHashMap::new, Collectors.counting()));
    }

    // ---------------------------------------------------------------------------------------

    @Test
    void posting_type_is_a_sealed_interface() {
        Class<?> type = new Dm2Support().postingType();
        assertTrue(type.isInterface(), type + " is not an interface");
        assertTrue(type.isSealed(), type + " is not sealed: nothing lists the flows (T6, 21 Dec)");
    }

    @TestFactory
    Stream<DynamicTest> every_case_posts_exactly_its_entries() {
        return allCases().stream().map(c -> DynamicTest.dynamicTest(c.name(), () -> {
            Dm2Support s = new Dm2Support();
            Transfer t = s.toTransfer(c.posting().apply(s), TransferId.newId());
            assertEquals(TransferStatus.POSTED, t.status());
            assertEquals(counted(c.expected()), lines(s, t), c.name());
        }));
    }

    @TestFactory
    Stream<DynamicTest> every_case_gets_its_group() {
        return allCases().stream().map(c -> DynamicTest.dynamicTest(c.name(), () -> {
            Dm2Support s = new Dm2Support();
            Transfer t = s.toTransfer(c.posting().apply(s), TransferId.newId());
            Dm2.Group g = s.group(t);
            assertTrue(c.groups().contains(g), c.name() + ": group " + g + ", expected one of " + c.groups());
        }));
    }

    @Test
    void every_permitted_flow_has_a_case() {
        Dm2Support s = new Dm2Support();
        Set<String> covered = new TreeSet<>();
        for (Case c : allCases()) {
            covered.add(c.posting().apply(s).getClass().getName());
        }
        Set<String> permitted = new TreeSet<>();
        for (Class<?> p : s.postingType().getPermittedSubclasses()) {
            permitted.add(p.getName());
        }
        Set<String> missing = new TreeSet<>(permitted);
        missing.removeAll(covered);
        assertTrue(missing.isEmpty(), "flows with no exact-entries case (add them to MyPostingCases): " + missing);
    }

    @Test
    void the_group_follows_from_the_stored_type() {
        // T6 (21 Dec): the type is stored, the group is derived from it. So one type, one group.
        Map<String, Dm2.Group> groupOfType = new HashMap<>();
        Map<String, String> typeOfFlow = new HashMap<>();
        for (Case c : allCases()) {
            Dm2Support s = new Dm2Support();
            Object posting = c.posting().apply(s);
            Transfer t = s.toTransfer(posting, TransferId.newId());
            String type = s.type(t);
            assertNotNull(type, c.name());
            assertFalse(type.isBlank(), c.name());
            Dm2.Group before = groupOfType.putIfAbsent(type, s.group(t));
            assertTrue(before == null || before == s.group(t),
                "type " + type + " has two groups, " + before + " and " + s.group(t) + ": the group can't follow from the type");
            String flow = posting.getClass().getName();
            String other = typeOfFlow.putIfAbsent(type, flow);
            assertTrue(other == null || other.equals(flow),
                "type " + type + " is stored by two flows, " + other + " and " + flow + ": check C (T2) can't tell them apart");
        }
    }

    @Test
    void the_transfer_gets_the_id_it_was_given() {
        Dm2Support s = new Dm2Support();
        TransferId id = TransferId.newId();
        assertEquals(id, s.toTransfer(s.payout("M", usdc("1"), usdc("0")), id).id());
    }

    @Test
    void a_reversal_mirrors_the_original_and_points_at_it() {
        Dm2Support s = new Dm2Support();
        Transfer original = s.toTransfer(s.payout("M", usdc("30.00"), usdc("0.50")), TransferId.newId());
        Transfer reversal = s.toTransfer(s.reversal(original, Dm2.Reason.MISTAKE), TransferId.newId());

        Map<Line, Long> mirrored = new HashMap<>();
        lines(s, original).forEach((l, n) -> mirrored.put(
            new Line(l.account(), l.side() == Direction.DEBIT ? Direction.CREDIT : Direction.DEBIT, l.amount()), n));
        assertEquals(mirrored, lines(s, reversal));
        assertEquals(original.id(), s.reverses(reversal).orElseThrow(() -> new AssertionError("no link to the original")));
        assertTrue(s.reverses(original).isEmpty(), "only a reversal points at another transfer");
    }

    @Test
    void a_reorg_reversal_carries_the_deposits_tx_hash() {
        // T5 (18-21 Dec): it carries the deposit's hash as evidence, so the hash alone can't be unique
        Dm2Support s = new Dm2Support();
        Transfer deposit = s.toTransfer(DEPOSIT_M.apply(s), TransferId.newId());
        assertEquals("0xa1", s.evidence(deposit).orElseThrow(() -> new AssertionError("deposit has no tx hash")));
        Transfer reversal = s.toTransfer(s.reversal(deposit, Dm2.Reason.REORG), TransferId.newId());
        assertEquals("0xa1", s.evidence(reversal).orElseThrow(() -> new AssertionError("reversal has no tx hash")));
    }

    @Test
    void an_account_in_the_wrong_role_is_refused() {
        Dm2Support s = new Dm2Support();
        Map<String, Function<Dm2Support, Object>> wrong = new LinkedHashMap<>();
        wrong.put("payout from fees", x -> x.payout("fees", usdc("1"), usdc("0")));
        wrong.put("transfer to fees", x -> x.transfer("M", "fees", usdc("1")));
        wrong.put("monthly fee from custody", x -> x.monthlyFee("custody", usdc("1")));
        wrong.put("assign unidentified to unidentified", x -> x.assignUnidentified("unidentified", usdc("1")));
        wrong.put("merchant credit to custody", x -> x.merchantCredit("custody", usdc("1")));
        wrong.put("cover a debt of fees", x -> x.coverDebt("fees", usdc("1")));
        List<String> passed = new ArrayList<>();
        wrong.forEach((name, posting) -> {
            try {
                s.toTransfer(posting.apply(s), TransferId.newId());
                passed.add(name);
            } catch (IllegalArgumentException expected) {
                // refused
            }
        });
        assertTrue(passed.isEmpty(), "posted with an account in the wrong role: " + passed);
    }

    @Test
    void cases_are_distinct() {
        Set<String> names = new HashSet<>();
        allCases().forEach(c -> assertTrue(names.add(c.name()), "two cases named " + c.name()));
    }
}
DM2_EOF
given MerchantGuardTest.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.runRetrying;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T8, given: the merchant guard, reserve -> post -> release (ADR 2, 18 Dec).
 * A race here = two loads, then two saves, in one thread.
 * Re-running the setup script rewrites this file.
 *
 * Words used below:
 *   balance    sum of M's posted entries
 *   available  balance minus the holds that still count
 *   conflict   save() throws StaleVersion: the decision read something that changed. Decide again.
 *   refusal    decide() returns Refused: not enough money, or the status says no.
 */
class MerchantGuardTest {

    final Dm2Support s = new Dm2Support();
    Transfer depositM;

    MerchantGuardTest() {
        depositM = run(s, s.deposit("M", usdc("50.00"), usdc("0"), "0xa1"));
    }

    // ---- ADR 2 Confirmation, line 1 ----

    @Test
    void two_payouts_decided_from_the_same_old_balance_exactly_one_passes() {
        Dm2.Decision d1 = s.decide(s.payout("M", usdc("40.00"), usdc("0")));
        Dm2.Decision d2 = s.decide(s.payout("M", usdc("40.00"), usdc("0")));
        staged(d1);
        assertInstanceOf(Dm2.Staged.class, d2, "the second decision was refused before the first was saved: "
            + "do both loads share one object? Each load must be a copy");

        s.save(staged(d1));
        assertThrows(Dm2.StaleVersion.class, () -> s.save(staged(d2)), "both decided from 50.00: the second save must conflict");

        refused(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));   // decided again: a refusal now
        assertEquals(usdc("50.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
    }

    // ---- ADR 2 Confirmation, lines 2 and 3: stopped between steps ----

    @Test
    void stopped_after_reserve_nothing_is_lost() {
        s.save(staged(s.decide(s.payout("M", usdc("40.00"), usdc("0")))));
        assertEquals(usdc("50.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
        assertEquals(usdc("50.00"), s.balance("custody"));
    }

    @Test
    void stopped_after_post_the_hold_is_not_subtracted_twice() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.post(p);
        assertEquals(usdc("10.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
        assertEquals(usdc("10.00"), s.balance("custody"));
    }

    @Test
    void release_twice_changes_nothing_and_post_twice_is_refused() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.post(p);
        s.release(p);
        s.release(p);
        assertThrows(RuntimeException.class, () -> s.post(p), "the same transfer id posted twice");
        assertEquals(usdc("10.00"), s.balance("M"));
        assertEquals(usdc("10.00"), s.available("M"));
    }

    // ---- what the guard checks ----

    @Test
    void the_fee_on_top_is_part_of_the_check() {
        refused(s.decide(s.payout("M", usdc("49.80"), usdc("0.50"))));
        run(s, s.payout("M", usdc("49.50"), usdc("0.50")));
        assertEquals(usdc("0"), s.balance("M"));
    }

    @Test
    void a_monthly_fee_m_cant_pay_is_refused_and_changes_nothing() {
        refused(s.decide(s.monthlyFee("M", usdc("60.00"))));
        assertEquals(usdc("50.00"), s.available("M"));
        assertEquals(usdc("0"), s.balance("fees"));
    }

    @Test
    void a_transfer_holds_on_the_sender_only() {
        Dm2.Staged t = staged(s.decide(s.transfer("M", "N", usdc("30.00"))));
        s.save(t);
        assertEquals(usdc("20.00"), s.available("M"));
        assertEquals(usdc("0"), s.available("N"), "N can't spend money that isn't posted yet");
        s.post(t);
        s.release(t);
        assertEquals(usdc("20.00"), s.balance("M"));
        assertEquals(usdc("30.00"), s.balance("N"));
        assertEquals(usdc("30.00"), s.available("N"));
    }

    @Test
    void the_same_unidentified_money_assigned_twice_exactly_one_passes() {
        // T1 event 6 (16 Dec): without a guard, unidentified goes to -12.00 and the gap doesn't move
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xa3"));
        Dm2.Staged a1 = staged(s.decide(s.assignUnidentified("N", usdc("12.00"))));
        Dm2.Staged a2 = staged(s.decide(s.assignUnidentified("M", usdc("12.00"))));
        s.save(a1);
        assertThrows(Dm2.StaleVersion.class, () -> s.save(a2));
        refused(s.decide(s.assignUnidentified("M", usdc("12.00"))));
    }

    // ---- no false conflicts ----

    @Test
    void payouts_of_different_merchants_do_not_conflict() {
        run(s, s.deposit("N", usdc("50.00"), usdc("0"), "0xb1"));
        Dm2.Staged pm = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        Dm2.Staged pn = staged(s.decide(s.payout("N", usdc("40.00"), usdc("0"))));
        s.save(pm);
        assertDoesNotThrow(() -> s.save(pn), "M and N share only custody, and nothing checks custody (ADR 2)");
    }

    @Test
    void a_deposit_does_not_make_a_payout_conflict() {
        // T5 (18-21 Dec): deposits never read or change M's version. A deposit the decision missed
        // only makes it too careful. Delete this test if you change that decision, and say why.
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        run(s, s.deposit("M", usdc("10.00"), usdc("0"), "0xa2"));
        assertDoesNotThrow(() -> s.save(p));
    }

    // ---- facts lower M too ----

    @Test
    void a_fact_posted_after_a_payout_was_decided_makes_that_decision_stale() {
        // the rule from 18 Dec: a write must change the version if it can turn a guarded decision into a wrong yes
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        run(s, s.reversal(depositM, Dm2.Reason.REORG));
        assertThrows(Dm2.StaleVersion.class, () -> s.save(p), "decided from 50.00, but the 50.00 is gone");
        refused(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        assertEquals(usdc("0"), s.balance("M"));
    }

    @Test
    void a_fact_is_never_refused_and_ends_up_posted_even_below_0() {
        Object reorg = s.reversal(depositM, Dm2.Reason.REORG);
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        Dm2.Staged r = staged(s.decide(reorg));   // a fact gets a yes, whatever the balance
        s.save(p);                                // the payout's hold lands first
        try {
            s.save(r);
        } catch (Dm2.StaleVersion conflict) {     // if your facts check what they loaded: decide again
            r = staged(s.decide(reorg));
            s.save(r);
        }
        s.post(r);
        s.release(r);
        s.post(p);
        s.release(p);
        assertEquals(usdc("-40.00"), s.balance("M"), "50 in, 40 out, then the 50 was reorged away");
        assertEquals(usdc("-40.00"), s.available("M"));
    }

    @Test
    void two_reorgs_of_the_same_deposit_race_and_only_one_posts() {
        // T5 (18-21 Dec): reversed at most once. Both decided before either posted, as in the
        // run where both agents saw 0 reversals and M ended at -30.00.
        Object reorg = s.reversal(depositM, Dm2.Reason.REORG);
        Dm2.Staged r1 = staged(s.decide(reorg));
        Dm2.Staged r2 = staged(s.decide(reorg));
        s.save(r1);
        s.post(r1);
        s.release(r1);
        try {
            s.save(r2);
            s.post(r2);
            fail("the same deposit was reversed twice");
        } catch (Dm2.StaleVersion conflict) {
            Dm2.Decision again = s.decide(reorg);
            if (again instanceof Dm2.Staged st) {
                assertThrows(RuntimeException.class, () -> {
                    s.save(st);
                    s.post(st);
                }, "the same deposit was reversed twice");
            }
        } catch (RuntimeException refusedByTheLog) {
            // e.g. a duplicate key on the link to the original
        }
        assertEquals(usdc("0"), s.balance("M"));
        assertEquals(usdc("0"), s.balance("custody"));
    }
}
DM2_EOF
given ClosingTest.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T8, given: closing, as designed in T5 (18-21 Dec).
 *   OPEN -> CLOSING   no conditions; changes the version, so decisions loaded before it go stale
 *   CLOSING           allows one decision: paying out the rest
 *   CLOSING -> CLOSED only with balance 0 and no hold that still counts
 *   deposits          never read the status: one can arrive after CLOSED (T10 finds it)
 * Re-running the setup script rewrites this file.
 */
class ClosingTest {

    final Dm2Support s = new Dm2Support();

    ClosingTest() {
        run(s, s.deposit("M", usdc("50.00"), usdc("0"), "0xa1"));
    }

    @Test
    void closing_refuses_new_decisions_but_pays_out_the_rest() {
        s.startClosing("M");
        assertEquals("CLOSING", s.status("M"));
        refused(s.decide(s.transfer("M", "N", usdc("10.00"))));
        refused(s.decide(s.payout("M", usdc("10.00"), usdc("0"))));   // not the rest
        run(s, s.payout("M", usdc("49.50"), usdc("0.50")));            // the rest, fee included
        s.finishClosing("M");
        assertEquals("CLOSED", s.status("M"));
    }

    @Test
    void start_closing_makes_an_older_decision_stale() {
        Dm2.Staged p = staged(s.decide(s.transfer("M", "N", usdc("10.00"))));
        s.startClosing("M");
        assertThrows(Dm2.StaleVersion.class, () -> s.save(p));
        refused(s.decide(s.transfer("M", "N", usdc("10.00"))));
    }

    @Test
    void closing_waits_for_holds_and_for_balance_0() {
        Dm2.Staged p = staged(s.decide(s.payout("M", usdc("40.00"), usdc("0"))));
        s.save(p);
        s.startClosing("M");
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "a hold still counts");
        s.post(p);
        s.release(p);
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "balance is 10.00");
        run(s, s.payout("M", usdc("10.00"), usdc("0")));
        s.finishClosing("M");
        assertEquals("CLOSED", s.status("M"));
    }

    @Test
    void only_a_closing_account_can_be_closed() {
        assertThrows(IllegalStateException.class, () -> s.finishClosing("M"), "OPEN -> CLOSED skips CLOSING");
        assertEquals("OPEN", s.status("M"));
    }

    @Test
    void a_deposit_after_closed_still_posts() {
        s.startClosing("M");
        run(s, s.payout("M", usdc("50.00"), usdc("0")));
        s.finishClosing("M");
        run(s, s.deposit("M", usdc("20.00"), usdc("0"), "0xa2"));
        assertEquals(usdc("20.00"), s.balance("M"));
        assertEquals("CLOSED", s.status("M"));
    }
}
DM2_EOF
given CompanyMoneyTest.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.refused;
import static com._0xnekros.payments.ledger.Steps.run;
import static com._0xnekros.payments.ledger.Steps.staged;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/**
 * DM2-lab T9, given: the company-money guard.
 *   company money = custody minus what we owe (M, N, unidentified). Must not go below 0.
 *   15 Dec: postings that lower it need a guard (fee withdrawal, merchant credit, ...).
 *   17 Dec: once facts can push a merchant below 0, a negative merchant counts as 0 here,
 *           or we spend money N is owed.
 *   ADR 2:  its own record with a version and no stored amount.
 * Re-running the setup script rewrites this file.
 */
class CompanyMoneyTest {

    final Dm2Support s = new Dm2Support();

    @Test
    void company_money_is_custody_minus_what_we_owe() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        assertEquals(usdc("1.50"), s.companyMoney());
        run(s, s.ownMoneyIn(usdc("10.00")));
        assertEquals(usdc("11.50"), s.companyMoney());
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xc1"));
        assertEquals(usdc("11.50"), s.companyMoney(), "unidentified money is owed too");
    }

    @Test
    void two_spends_that_together_exceed_company_money_exactly_one_passes() {
        // T1 Q1 (16 Dec): they share no account, but both spend company money
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        Dm2.Staged c = staged(s.decide(s.merchantCredit("N", usdc("1.00"))));
        s.save(w);
        assertThrows(Dm2.StaleVersion.class, () -> s.save(c));
        refused(s.decide(s.merchantCredit("N", usdc("1.00"))));
        s.post(w);
        s.release(w);
        assertEquals(usdc("0.50"), s.companyMoney());
    }

    @Test
    void spending_exactly_all_of_it_passes() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.feeWithdrawal(usdc("1.00")));
        assertEquals(usdc("0"), s.companyMoney());
        refused(s.decide(s.feeWithdrawal(usdc("0.000001"))));
    }

    @Test
    void a_payout_does_not_make_a_withdrawal_conflict() {
        // ADR 2: only postings that lower company money touch its record. A payout raises it by the fee.
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        run(s, s.payout("M", usdc("10.00"), usdc("0.10")));
        assertDoesNotThrow(() -> s.save(w));
    }

    @Test
    void a_reorg_lowers_company_money_and_makes_an_older_spend_stale() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.50"))));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        assertEquals(usdc("0.50"), s.companyMoney());
        assertThrows(Dm2.StaleVersion.class, () -> s.save(w));
        refused(s.decide(s.feeWithdrawal(usdc("1.50"))));
    }

    @Test
    void a_negative_merchant_counts_as_0() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("200.00"), usdc("0"), "0xb1"));
        run(s, s.payout("M", usdc("60.00"), usdc("0")));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        run(s, s.ownMoneyIn(usdc("5.00")));
        // custody 145.00 | M -60.00 | N 200.00
        // counting M as -60.00, the gap is 5.00 and a 1.00 withdrawal would pass: paid with N's money
        assertEquals(usdc("-60.00"), s.balance("M"));
        assertEquals(usdc("-55.00"), s.companyMoney());
        refused(s.decide(s.feeWithdrawal(usdc("1.00"))));
    }

    @Test
    void covering_a_debt_books_the_loss_but_spends_nothing_more() {
        Transfer depM = run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("200.00"), usdc("0"), "0xb1"));
        run(s, s.payout("M", usdc("60.00"), usdc("0")));
        run(s, s.reversal(depM, Dm2.Reason.REORG));
        run(s, s.ownMoneyIn(usdc("61.00")));
        // custody 201.00 | M -60.00 | N 200.00
        assertEquals(usdc("1.00"), s.companyMoney());
        run(s, s.coverDebt("M", usdc("60.00")));
        assertEquals(usdc("0"), s.balance("M"));
        assertEquals(usdc("1.00"), s.companyMoney());
        refused(s.decide(s.coverDebt("M", usdc("1.01"))));   // M is at 0 now: all of it would be company money
    }

    @Test
    void a_correction_that_pushes_a_merchant_below_0_makes_an_older_spend_stale() {
        // the plain gap doesn't move here; company money does
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
        Transfer mToN = run(s, s.transfer("M", "N", usdc("30.00")));
        run(s, s.payout("N", usdc("79.50"), usdc("0")));
        Dm2.Staged w = staged(s.decide(s.feeWithdrawal(usdc("1.00"))));
        run(s, s.reversal(mToN, Dm2.Reason.MISTAKE));
        // custody 70.50 | M 99.00 | N -30.00
        assertEquals(usdc("-28.50"), s.companyMoney());
        assertThrows(Dm2.StaleVersion.class, () -> s.save(w));
        refused(s.decide(s.feeWithdrawal(usdc("1.00"))));
    }
}
DM2_EOF
given DetectingChecksTest.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.Steps.run;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * DM2-lab T10, given: detecting checks. They run over everything posted and prevent nothing.
 * Codes, from T2 (16 Dec) and T5 (18-21 Dec):
 *   A               an account we owe (M, N, unidentified) is below 0
 *   B               company money is below 0
 *   C               a transfer lowers company money, but its group isn't guarded
 *   F               a deposit changes company money by something other than its agreed fee
 *   CLOSED_NONZERO  a CLOSED account holds money
 * C and F have no given test: you make them fire by breaking your own code (workbook, T10).
 * Re-running the setup script rewrites this file.
 */
class DetectingChecksTest {

    final Dm2Support s = new Dm2Support();

    DetectingChecksTest() {
        run(s, s.deposit("M", usdc("100.00"), usdc("1.00"), "0xa1"));
        run(s, s.deposit("N", usdc("50.00"), usdc("0.50"), "0xb1"));
    }

    @Test
    void a_normal_day_finds_nothing() {
        run(s, s.payout("M", usdc("30.00"), usdc("0.30")));
        run(s, s.transfer("N", "M", usdc("20.00")));
        run(s, s.monthlyFee("M", usdc("5.00")));
        run(s, s.unidentifiedDeposit(usdc("12.00"), "0xc1"));
        run(s, s.assignUnidentified("N", usdc("12.00")));
        run(s, s.feeWithdrawal(usdc("2.00")));
        run(s, s.merchantCredit("N", usdc("3.00")));
        run(s, s.ownMoneyIn(usdc("10.00")));
        assertEquals(Set.of(), s.findings());
    }

    @Test
    void a_payout_past_the_balance_is_found() {
        s.postUnguarded(s.payout("M", usdc("120.00"), usdc("0")));
        assertTrue(s.findings().contains("A"), "M is at -21.00: " + s.findings());
    }

    @Test
    void spending_more_company_money_than_we_have_is_found() {
        s.postUnguarded(s.feeWithdrawal(usdc("5.00")));
        assertTrue(s.findings().contains("B"), "company money is -3.50: " + s.findings());
        assertFalse(s.findings().contains("A"), "no merchant is below 0");
    }

    @Test
    void a_reorg_below_0_posts_and_is_found() {
        // T3 rule, line 3 (17 Dec): a fact always goes through, even below 0, and raises an alert
        Transfer dep = run(s, s.deposit("M", usdc("10.00"), usdc("0"), "0xa2"));
        run(s, s.payout("M", usdc("109.00"), usdc("0")));
        run(s, s.reversal(dep, Dm2.Reason.REORG));
        assertEquals(usdc("-10.00"), s.balance("M"));
        assertTrue(s.findings().contains("A"), s.findings().toString());
    }

    @Test
    void money_in_a_closed_account_is_found() {
        s.startClosing("M");
        run(s, s.payout("M", usdc("99.00"), usdc("0")));
        s.finishClosing("M");
        assertEquals(Set.of(), s.findings());
        run(s, s.deposit("M", usdc("20.00"), usdc("0.20"), "0xa3"));
        assertTrue(s.findings().contains("CLOSED_NONZERO"), s.findings().toString());
    }

    @Test
    void an_unguarded_merchant_credit_past_company_money_is_found() {
        s.postUnguarded(s.merchantCredit("N", usdc("2.00")));
        assertTrue(s.findings().contains("B"), "company money is -0.50: " + s.findings());
    }
}
DM2_EOF
yours Dm2Support.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import java.util.Optional;
import java.util.Set;

/*
 * DM2-lab: the only class the DM2-lab tests call. YOURS: the setup script creates it once and
 * never overwrites it. Wire each method to your own design; the tests don't assume one.
 *
 * Rules for this file:
 *   - Keep the method names and parameter types: the given tests and Steps call them.
 *   - You may narrow a return type (Object -> your sealed posting interface) once it exists.
 *   - It lives in test sources on purpose. The in-memory stores in here are scaffolding for the
 *     races; DM3.2 replaces them with a repository port and an in-memory adapter in main.
 *     Domain logic (posting rules, guards, the hold, available, company money, checks) goes in
 *     main, package-private. This class only loads, calls your code, and saves.
 *
 * The chart, opened in the constructor, all USDC. Tests name accounts by these strings:
 *
 *   custody           the wallet we hold stablecoins in for merchants      asset
 *   M, N              two merchants: what we owe each                       liability
 *   unidentified      money that arrived, owner not known yet               liability
 *   fees              our fee revenue                                       revenue
 *   company_wallet    our own wallet, outside custody                       asset
 *   credits_expense   what we give merchants out of our pocket              expense
 *
 * Every method below throws until its task is done. Run one task's tests at a time:
 *   ./gradlew :ledger:test --tests '*PostingRulesTest'     T7
 *   ./gradlew :ledger:test --tests '*MerchantGuardTest' --tests '*ClosingTest'     T8
 *   ./gradlew :ledger:test --tests '*CompanyMoneyTest'     T9
 *   ./gradlew :ledger:test --tests '*DetectingChecksTest'  T10
 */
final class Dm2Support {

    Dm2Support() {
        // TODO(T7): open the chart above
    }

    AccountId id(String name) {
        throw todo("T7");
    }

    // ===== T7: posting rules. No store and no guard: build the posting, turn it into a Transfer. =====
    // Each returns YOUR posting (one record per flow). Throw IllegalArgumentException for an
    // account in the wrong role, here or in toTransfer.

    /** Gross arrives on chain for a known merchant; fee taken out of it. */
    Object deposit(String merchant, Money gross, Money fee, String txHash) {
        throw todo("T7");
    }

    /** Money arrives on chain and we can't tell whose it is. */
    Object unidentifiedDeposit(Money gross, String txHash) {
        throw todo("T7");
    }

    /** We move our own money from company_wallet into custody. */
    Object ownMoneyIn(Money amount) {
        throw todo("T7");
    }

    /** The merchant sends amount to an outside address; fee charged on top. */
    Object payout(String merchant, Money amount, Money fee) {
        throw todo("T7");
    }

    /** One merchant pays another inside the platform. */
    Object transfer(String from, String to, Money amount) {
        throw todo("T7");
    }

    Object monthlyFee(String merchant, Money fee) {
        throw todo("T7");
    }

    /** We found out whose the unidentified money is. */
    Object assignUnidentified(String to, Money amount) {
        throw todo("T7");
    }

    /** Our own money leaves custody for company_wallet. */
    Object feeWithdrawal(Money amount) {
        throw todo("T7");
    }

    /** We give a merchant money out of our pocket (downtime, goodwill). */
    Object merchantCredit(String merchant, Money amount) {
        throw todo("T7");
    }

    /** A merchant is below 0 and we pay the difference. */
    Object coverDebt(String merchant, Money amount) {
        throw todo("T7");
    }

    /** Undo a posted transfer: REORG = the chain dropped it (a fact), MISTAKE = we booked it wrong. */
    Object reversal(Transfer original, Dm2.Reason reason) {
        throw todo("T7");
    }

    /** Your posting rule. */
    Transfer toTransfer(Object posting, TransferId id) {
        throw todo("T7");
    }

    /** Your sealed interface, e.g. Posting.class. */
    Class<?> postingType() {
        throw todo("T7");
    }

    Dm2.Group group(Transfer t) {
        throw todo("T7");
    }

    /** The type the transfer stores, as text (DEPOSIT, PAYOUT, ...). */
    String type(Transfer t) {
        throw todo("T7");
    }

    /** The tx hash it carries as evidence, if any. */
    Optional<String> evidence(Transfer t) {
        throw todo("T7");
    }

    /** The transfer this one reverses, if it's a reversal. */
    Optional<TransferId> reverses(Transfer t) {
        throw todo("T7");
    }

    // ===== T8: the merchant guard. A store, and every posting in steps. =====
    // Each step is its own "commit": save, post and release must each work if the process
    // stops right after it. A posting that has nothing to do in a step does nothing there.

    /** Load what the decision reads and decide. Saves NOTHING. */
    Dm2.Decision decide(Object posting) {
        throw todo("T8");
    }

    /** Step 1. Throws Dm2.StaleVersion if something the decision read has changed since it was loaded. */
    void save(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** Step 2. */
    void post(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** Step 3. Calling it twice changes nothing. */
    void release(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** A posted transfer, by id. */
    Transfer transfer(TransferId id) {
        throw todo("T8");
    }

    /** Computed from posted entries, positive on the account's normal side. */
    Money balance(String name) {
        throw todo("T8");
    }

    Money available(String name) {
        throw todo("T8");
    }

    String status(String name) {
        throw todo("T8");
    }

    /** OPEN -> CLOSING. Runs at once: load, change, save. */
    void startClosing(String name) {
        throw todo("T8");
    }

    /** CLOSING -> CLOSED, or IllegalStateException if not allowed. Runs at once. */
    void finishClosing(String name) {
        throw todo("T8");
    }

    // ===== T9 =====

    /** custody minus what we owe, as your company-money rule counts it. */
    Money companyMoney() {
        throw todo("T9");
    }

    // ===== T10 =====

    /**
     * The "admin endpoint" from T3 (17 Dec): posts without deciding, holding or checking.
     * Only the T10 tests call it, to make damage your detecting checks must find.
     */
    void postUnguarded(Object posting) {
        throw todo("T10");
    }

    /** Codes of the detecting checks that fire right now, e.g. Set.of("A", "B"). */
    Set<String> findings() {
        throw todo("T10");
    }

    private static UnsupportedOperationException todo(String task) {
        return new UnsupportedOperationException("TODO(" + task + "): Dm2Support");
    }
}
DM2_EOF
yours MyPostingCases.java <<'DM2_EOF'
package com._0xnekros.payments.ledger;

import java.util.List;

/*
 * DM2-lab T7. YOURS: created once, never overwritten.
 * PostingRulesTest runs these after its given cases. If you add a posting record that no given
 * case produces, every_permitted_flow_has_a_case fails until you add its case here.
 * Write the expected entries by hand, from the event, before looking at your code.
 */
final class MyPostingCases {

    private MyPostingCases() {
    }

    static final List<PostingRulesTest.Case> EXTRA = List.of();
}
DM2_EOF

cat <<'MSG'

Done. Next:
  ./gradlew :ledger:test        your 61 tests pass; 67 new ones fail with TODO(T7) ... TODO(T10)
  open dm2-lab-workbook.html    T7 starts with questions: answer them in chat before coding
MSG
