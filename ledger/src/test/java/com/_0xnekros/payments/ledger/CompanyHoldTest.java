package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A company hold: a transfer's legs, set aside. It has no amount, only legs. */
class CompanyHoldTest {

    final TestAccounts a = new TestAccounts();
    final TransferId id = TransferId.newId();
    final Entry debitN = Entry.debit(a.n.id(), usdc("30"));
    final Entry creditM = Entry.credit(a.m.id(), usdc("30"));
    final Transfer transfer = new MerchantTransfer(a.n, a.m, usdc("30")).toTransfer(id);

    @Test
    void it_carries_all_the_legs_of_its_transfer() {
        CompanyHold hold = CompanyHold.active(transfer);
        assertEquals(id, hold.transferId());
        assertEquals(Currency.USDC, hold.currency());
        assertEquals(List.of(debitN, creditM), hold.entries());
        assertTrue(hold.isActive());
        assertFalse(hold.isReleased());
    }

    @Test
    void released_keeps_everything_but_the_status() {
        CompanyHold hold = CompanyHold.active(transfer).released();
        assertEquals(new CompanyHold(id, Currency.USDC, List.of(debitN, creditM), HoldStatus.RELEASED), hold);
        assertTrue(hold.isReleased());
        assertFalse(hold.isActive());
    }

    @Test
    void it_matches_the_same_id_and_legs_in_any_order() {
        assertTrue(CompanyHold.active(transfer).matches(transfer));
        CompanyHold reordered = new CompanyHold(id, Currency.USDC, List.of(creditM, debitN), HoldStatus.ACTIVE);
        assertTrue(reordered.matches(transfer));
    }

    @Test
    void it_does_not_match_another_id_amount_account_or_direction() {
        CompanyHold hold = CompanyHold.active(transfer);
        assertFalse(hold.matches(new MerchantTransfer(a.n, a.m, usdc("30")).toTransfer(TransferId.newId())));
        assertFalse(hold.matches(new MerchantTransfer(a.n, a.m, usdc("40")).toTransfer(id)));
        assertFalse(hold.matches(new MerchantTransfer(a.n, a.k, usdc("30")).toTransfer(id)));
        assertFalse(hold.matches(new MerchantTransfer(a.m, a.n, usdc("30")).toTransfer(id)));
    }

    @Test
    void equal_legs_are_counted_not_just_found() {
        // The same two distinct legs, but a different number of each.
        Entry debitN15 = Entry.debit(a.n.id(), usdc("15"));
        Entry creditM15 = Entry.credit(a.m.id(), usdc("15"));
        CompanyHold once = new CompanyHold(id, Currency.USDC, List.of(debitN15, creditM15), HoldStatus.ACTIVE);
        assertFalse(once.matches(
            TransferSupport.posted(id, List.of(debitN15, debitN15, creditM15, creditM15))));
    }

    @Test
    void its_legs_are_a_copy() {
        List<Entry> legs = new ArrayList<>(List.of(debitN, creditM));
        CompanyHold hold = new CompanyHold(id, Currency.USDC, legs, HoldStatus.ACTIVE);
        legs.clear();
        assertEquals(List.of(debitN, creditM), hold.entries());
        assertThrows(UnsupportedOperationException.class, () -> hold.entries().clear());
    }

    @Test
    void it_refuses_nulls_no_legs_and_a_leg_in_another_currency() {
        List<Entry> legs = List.of(debitN, creditM);
        assertThrows(NullPointerException.class, () -> new CompanyHold(null, Currency.USDC, legs, HoldStatus.ACTIVE));
        assertThrows(NullPointerException.class, () -> new CompanyHold(id, null, legs, HoldStatus.ACTIVE));
        assertThrows(NullPointerException.class, () -> new CompanyHold(id, Currency.USDC, null, HoldStatus.ACTIVE));
        assertThrows(NullPointerException.class, () -> new CompanyHold(id, Currency.USDC, legs, null));
        assertThrows(IllegalArgumentException.class,
            () -> new CompanyHold(id, Currency.USDC, List.of(), HoldStatus.ACTIVE));
        assertThrows(IllegalArgumentException.class, () -> new CompanyHold(id, Currency.USDC,
            List.of(debitN, Entry.credit(a.eurMerchant.id(), eurc("30"))), HoldStatus.ACTIVE));
    }
}
