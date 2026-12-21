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
