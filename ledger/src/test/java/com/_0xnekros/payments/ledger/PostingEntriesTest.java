package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every flow posts exactly the entries its event calls for, with its type and group.
 * Expected entries are written by hand from the events (gap table, 16 Dec), not from the records.
 * A flow that exists in Posting but has no case here fails every_posting_has_a_case.
 * Cases are static data; each run gets fresh accounts.
 */
class PostingEntriesTest {

    final TestAccounts a = new TestAccounts();

    /** One expected entry, with the account picked from the run's accounts. */
    record Line(Function<TestAccounts, Account> account, Direction side, String amount) {
        Entry in(TestAccounts a) {
            return new Entry(account.apply(a).id(), side, usdc(amount));
        }
    }

    record Case(String name, Function<TestAccounts, Posting> posting, TransferType type, TransferGroup group, List<Line> expected) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Line D(Function<TestAccounts, Account> account, String amount) {
        return new Line(account, Direction.DEBIT, amount);
    }

    static Line C(Function<TestAccounts, Account> account, String amount) {
        return new Line(account, Direction.CREDIT, amount);
    }

    static Case of(String name, Function<TestAccounts, Posting> posting, TransferType type, TransferGroup group, Line... expected) {
        return new Case(name, posting, type, group, List.of(expected));
    }

    static Transfer depositOfM(TestAccounts a) {
        return new Deposit(a.custody, a.m, a.fees, usdc("100.00"), usdc("1.00"), "0xa1").toTransfer(TransferId.newId());
    }

    static Transfer creditToN(TestAccounts a) {
        return new MerchantCredit(a.n, a.creditsExpense, usdc("3.00")).toTransfer(TransferId.newId());
    }

    static Stream<Case> cases() {
        return Stream.of(
            of("deposit, fee taken out",
                a -> new Deposit(a.custody, a.m, a.fees, usdc("100.00"), usdc("1.00"), "0xa1"),
                TransferType.DEPOSIT, TransferGroup.RAISE,
                D(a -> a.custody, "100.00"), C(a -> a.m, "99.00"), C(a -> a.fees, "1.00")),
            of("deposit, no fee",
                a -> new Deposit(a.custody, a.m, a.fees, usdc("40.00"), usdc("0"), "0xa2"),
                TransferType.DEPOSIT, TransferGroup.RAISE,
                D(a -> a.custody, "40.00"), C(a -> a.m, "40.00")),
            of("unidentified deposit",
                a -> new UnidentifiedDeposit(a.custody, a.unidentified, usdc("12.00"), "0xa3"),
                TransferType.UNIDENTIFIED_DEPOSIT, TransferGroup.RAISE,
                D(a -> a.custody, "12.00"), C(a -> a.unidentified, "12.00")),
            of("our money into custody",
                a -> new CustodyTopUp(a.custody, a.companyWallet, usdc("50.00")),
                TransferType.CUSTODY_TOP_UP, TransferGroup.RAISE,
                D(a -> a.custody, "50.00"), C(a -> a.companyWallet, "50.00")),
            of("payout, fee on top",
                a -> new Payout(a.m, a.custody, a.fees, usdc("30.00"), usdc("0.50")),
                TransferType.PAYOUT, TransferGroup.DECISION,
                D(a -> a.m, "30.50"), C(a -> a.custody, "30.00"), C(a -> a.fees, "0.50")),
            of("payout, no fee",
                a -> new Payout(a.m, a.custody, a.fees, usdc("30.00"), usdc("0")),
                TransferType.PAYOUT, TransferGroup.DECISION,
                D(a -> a.m, "30.00"), C(a -> a.custody, "30.00")),
            of("transfer M to N",
                a -> new MerchantTransfer(a.m, a.n, usdc("20.00")),
                TransferType.MERCHANT_TRANSFER, TransferGroup.DECISION,
                D(a -> a.m, "20.00"), C(a -> a.n, "20.00")),
            of("monthly fee",
                a -> new MonthlyFee(a.m, a.fees, usdc("5.00")),
                TransferType.MONTHLY_FEE, TransferGroup.DECISION,
                D(a -> a.m, "5.00"), C(a -> a.fees, "5.00")),
            of("assign unidentified to N",
                a -> new UnidentifiedAssignment(a.unidentified, a.n, usdc("12.00")),
                TransferType.UNIDENTIFIED_ASSIGNMENT, TransferGroup.DECISION,
                D(a -> a.unidentified, "12.00"), C(a -> a.n, "12.00")),
            of("fee withdrawal to our wallet",
                a -> new FeeWithdrawal(a.companyWallet, a.custody, usdc("1.00")),
                TransferType.FEE_WITHDRAWAL, TransferGroup.DECISION,
                D(a -> a.companyWallet, "1.00"), C(a -> a.custody, "1.00")),
            of("merchant credit",
                a -> new MerchantCredit(a.n, a.creditsExpense, usdc("3.00")),
                TransferType.MERCHANT_CREDIT, TransferGroup.DECISION,
                D(a -> a.creditsExpense, "3.00"), C(a -> a.n, "3.00")),
            of("cover a merchant's debt",
                a -> new DebtCover(a.m, a.creditsExpense, usdc("50.50")),
                TransferType.DEBT_COVER, TransferGroup.DECISION,
                D(a -> a.creditsExpense, "50.50"), C(a -> a.m, "50.50")),
            of("reversal after a reorg",
                a -> new Reversal(depositOfM(a), ReversalReason.REORG),
                TransferType.REORG_REVERSAL, TransferGroup.FACT,
                C(a -> a.custody, "100.00"), D(a -> a.m, "99.00"), D(a -> a.fees, "1.00")),
            of("reversal of our mistake",
                a -> new Reversal(creditToN(a), ReversalReason.MISTAKE),
                TransferType.MISTAKE_REVERSAL, TransferGroup.CORRECTION,
                C(a -> a.creditsExpense, "3.00"), D(a -> a.n, "3.00"))
        );
    }

    /** Entries as "D M 30.50" lines with a count each: order doesn't matter, duplicates do. */
    Map<String, Long> lines(List<Entry> entries) {
        return entries.stream().map(a::show)
            .collect(Collectors.groupingBy(s -> s, LinkedHashMap::new, Collectors.counting()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void each_flow_posts_exactly_its_entries(Case c) {
        Transfer t = c.posting().apply(a).toTransfer(TransferId.newId());
        assertEquals(TransferStatus.POSTED, t.status());
        List<Entry> expected = c.expected().stream().map(l -> l.in(a)).toList();
        assertEquals(lines(expected), lines(t.entries()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void each_flow_stores_its_type_and_gets_its_group(Case c) {
        Transfer t = c.posting().apply(a).toTransfer(TransferId.newId());
        assertEquals(c.type(), t.type());
        assertEquals(c.group(), t.type().group());
    }

    @Test
    void every_posting_has_a_case() {
        Set<String> covered = new TreeSet<>();
        cases().forEach(c -> covered.add(c.posting().apply(a).getClass().getName()));
        Set<String> missing = new TreeSet<>();
        for (Class<?> p : Posting.class.getPermittedSubclasses()) {
            missing.add(p.getName());
        }
        missing.removeAll(covered);
        assertTrue(missing.isEmpty(), "postings with no expected-entries case: " + missing);
    }

    @Test
    void every_type_is_produced_by_some_case() {
        Set<TransferType> produced = cases().map(Case::type).collect(Collectors.toSet());
        List<TransferType> missing = new ArrayList<>();
        for (TransferType t : TransferType.values()) {
            if (!produced.contains(t)) {
                missing.add(t);
            }
        }
        assertTrue(missing.isEmpty(), "types no case produces: " + missing);
    }

    @Test
    void postings_cant_be_used_outside_the_package() {
        // 22 Dec: public records let another package post a payout with no guard
        assertFalse(Modifier.isPublic(Posting.class.getModifiers()), "Posting is public");
        List<String> open = new ArrayList<>();
        for (Class<?> p : Posting.class.getPermittedSubclasses()) {
            if (Modifier.isPublic(p.getModifiers())) {
                open.add(p.getSimpleName());
            }
        }
        assertTrue(open.isEmpty(), "public postings: " + open);
    }

    @Test
    void the_transfer_gets_the_id_it_was_given() {
        TransferId id = TransferId.newId();
        assertEquals(id, new Payout(a.m, a.custody, a.fees, usdc("1"), usdc("0")).toTransfer(id).id());
    }
}
