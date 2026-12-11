package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static com._0xnekros.payments.ledger.TransferSupport.posted;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** T3. Given: make it pass, whichever assembly style you choose. */
class TransferTest {

    final AccountId a = AccountId.newId();
    final AccountId b = AccountId.newId();
    final AccountId c = AccountId.newId();

    static String messageOf(Runnable r) {
        return assertThrows(IllegalArgumentException.class, r::run).getMessage();
    }

    @Test
    void posts_a_balanced_transfer() {
        TransferId id = TransferId.newId();
        Transfer t = posted(id, List.of(Entry.debit(a, usdc("100")), Entry.credit(b, usdc("100"))));
        assertEquals(id, t.id());
        assertEquals(TransferStatus.POSTED, t.status());
        assertEquals(2, t.entries().size());
    }

    @Test
    void R1_needs_at_least_two_entries() {
        String one = messageOf(() -> posted(TransferId.newId(), List.of(Entry.debit(a, usdc("1")))));
        assertTrue(one.contains("at least 2"), one);
        String none = messageOf(() -> posted(TransferId.newId(), List.of()));
        assertTrue(none.contains("at least 2"), none);
    }

    @Test
    void R2_is_bounded_and_the_root_enforces_the_bound() {
        List<Entry> max = new ArrayList<>();
        for (int i = 0; i < Transfer.MAX_ENTRIES - 1; i++) max.add(Entry.debit(a, usdc("1")));
        max.add(Entry.credit(b, usdc(String.valueOf(Transfer.MAX_ENTRIES - 1))));
        assertEquals(Transfer.MAX_ENTRIES, posted(TransferId.newId(), max).entries().size());

        List<Entry> tooMany = new ArrayList<>();
        for (int i = 0; i < Transfer.MAX_ENTRIES; i++) tooMany.add(Entry.debit(a, usdc("1")));
        tooMany.add(Entry.credit(b, usdc(String.valueOf(Transfer.MAX_ENTRIES))));
        String msg = messageOf(() -> posted(TransferId.newId(), tooMany));
        assertTrue(msg.contains("at most " + Transfer.MAX_ENTRIES), msg);
    }

    @Test
    void R3_debits_must_equal_credits() {
        String msg = messageOf(() -> posted(TransferId.newId(),
                List.of(Entry.debit(a, usdc("100")), Entry.credit(b, usdc("99.999999")))));
        assertTrue(msg.contains("debits") && msg.contains("USDC"), msg);
    }

    @Test
    void R3_holds_per_currency_not_across_currencies() {
        // same numbers, different currencies: NOT balanced
        String msg = messageOf(() -> posted(TransferId.newId(),
                List.of(Entry.debit(a, usdc("100")), Entry.credit(b, eurc("100")))));
        assertTrue(msg.contains("debits"), msg);

        // each currency balanced on its own: fine (an FX transfer has this shape)
        Transfer fx = posted(TransferId.newId(), List.of(
                Entry.debit(a, usdc("100")), Entry.credit(b, usdc("100")),
                Entry.debit(b, eurc("92")), Entry.credit(c, eurc("92"))));
        assertEquals(4, fx.entries().size());
    }

    @Test
    void R3_sums_never_wrap_around() {
        // with plain long `+` this order wraps to exactly 0 and looks balanced
        Money max = Money.ofMinor(Long.MAX_VALUE, Currency.USDC);
        Money one = Money.ofMinor(1, Currency.USDC);
        assertThrows(ArithmeticException.class, () -> posted(TransferId.newId(), List.of(
                Entry.debit(a, max), Entry.debit(a, one), Entry.credit(b, max), Entry.credit(b, one))));
    }

    @Test
    void R4_entries_cannot_be_modified_through_the_getter() {
        Transfer t = posted(TransferId.newId(), List.of(Entry.debit(a, usdc("5")), Entry.credit(b, usdc("5"))));
        assertThrows(UnsupportedOperationException.class, () -> t.entries().add(Entry.debit(c, usdc("1"))));
        assertThrows(UnsupportedOperationException.class, () -> t.entries().clear());
    }

    @Test
    void R4_the_callers_list_cannot_reach_inside() {
        List<Entry> mine = new ArrayList<>(List.of(Entry.debit(a, usdc("5")), Entry.credit(b, usdc("5"))));
        Transfer t = posted(TransferId.newId(), mine);
        mine.add(Entry.debit(c, usdc("1000")));
        mine.clear();
        assertEquals(2, t.entries().size());
    }

    @Test
    void R4_nothing_changes_after_posting() {
        Transfer t = posted(TransferId.newId(), List.of(Entry.debit(a, usdc("5")), Entry.credit(b, usdc("5"))));
        List<Entry> before = List.copyOf(t.entries());
        try {
            TransferSupport.attemptChangeAfterPosting(t, Entry.debit(c, usdc("1")));
        } catch (UnsupportedOperationException e) {
            if (String.valueOf(e.getMessage()).startsWith("TODO")) throw e;   // not filled in yet
        } catch (RuntimeException expected) {
            // refusing is fine
        }
        assertEquals(before, t.entries());
        assertEquals(TransferStatus.POSTED, t.status());
    }

    @Test
    void nulls_are_rejected() {
        assertThrows(NullPointerException.class, () -> posted(null, List.of(Entry.debit(a, usdc("1")), Entry.credit(b, usdc("1")))));
        assertThrows(NullPointerException.class, () -> posted(TransferId.newId(), null));
        List<Entry> withNull = new ArrayList<>();
        withNull.add(Entry.debit(a, usdc("1")));
        withNull.add(null);
        assertThrows(NullPointerException.class, () -> posted(TransferId.newId(), withNull));
    }
}
