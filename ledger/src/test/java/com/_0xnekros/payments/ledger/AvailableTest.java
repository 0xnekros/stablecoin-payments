package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * available = balance − ACTIVE holds whose transfer isn't posted yet (ADR 2; T8 Q2, 23 Dec).
 * Pure: the lists are handed in.
 */
class AvailableTest {

    final TestAccounts a = new TestAccounts();
    final TransferId p = TransferId.newId();

    Transfer deposit(String gross) {
        return new Deposit(a.custody, a.m, a.fees, usdc(gross), usdc("0"), "0xa1").toTransfer(TransferId.newId());
    }

    Transfer payoutP(String amount) {
        return new Payout(a.m, a.custody, a.fees, usdc(amount), usdc("0")).toTransfer(p);
    }

    @Test
    void balance_is_the_sum_of_the_accounts_entries_on_its_normal_side() {
        List<Transfer> ts = List.of(deposit("50.00"), payoutP("40.00"));
        assertEquals(usdc("10.00"), Available.balance(a.m, ts));
        assertEquals(usdc("10.00"), Available.balance(a.custody, ts));
        assertEquals(usdc("0"), Available.balance(a.n, ts));
    }

    @Test
    void an_active_hold_counts_while_its_transfer_is_not_posted() {
        List<Hold> holds = List.of(Hold.active(p, a.m.id(), usdc("40.00")));
        List<Transfer> ts = List.of(deposit("50.00"));
        assertEquals(usdc("40.00"), Available.holdsCounting(a.m, holds, ts));
        assertEquals(usdc("10.00"), Available.of(a.m, holds, ts));
    }

    @Test
    void once_its_transfer_is_posted_the_hold_stops_counting() {
        List<Hold> holds = List.of(Hold.active(p, a.m.id(), usdc("40.00")));
        List<Transfer> ts = List.of(deposit("50.00"), payoutP("40.00"));
        assertEquals(usdc("0"), Available.holdsCounting(a.m, holds, ts));
        assertEquals(usdc("10.00"), Available.of(a.m, holds, ts), "40.00 counted once, not twice");
    }

    @Test
    void a_released_hold_never_counts() {
        List<Hold> holds = List.of(Hold.active(p, a.m.id(), usdc("40.00")).released());
        assertEquals(usdc("50.00"), Available.of(a.m, holds, List.of(deposit("50.00"))));
    }

    @Test
    void another_accounts_hold_does_not_count() {
        List<Hold> holds = List.of(Hold.active(p, a.n.id(), usdc("40.00")));
        assertEquals(usdc("50.00"), Available.of(a.m, holds, List.of(deposit("50.00"))));
    }

    @Test
    void available_can_be_below_0() {
        // a fact's hold is never refused (T3 line 3)
        List<Hold> holds = List.of(Hold.active(TransferId.newId(), a.m.id(), usdc("50.00")),
                                   Hold.active(TransferId.newId(), a.m.id(), usdc("40.00")));
        assertEquals(usdc("-40.00"), Available.of(a.m, holds, List.of(deposit("50.00"))));
    }
}
