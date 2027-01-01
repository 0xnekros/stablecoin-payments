package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A reversal swaps the original's sides, points at it, and carries the tx hash only for a reorg.
 * It never reverses another reversal: a wrong reversal is fixed by posting the original again,
 * through its own guard (21 Dec, Q4).
 */
class ReversalTest {

    final TestAccounts a = new TestAccounts();

    Transfer payout() {
        return new Payout(a.m, a.custody, a.fees, usdc("30.00"), usdc("0.50")).toTransfer(TransferId.newId());
    }

    Transfer deposit() {
        return new Deposit(a.custody, a.m, a.fees, usdc("100.00"), usdc("1.00"), "0xa1").toTransfer(TransferId.newId());
    }

    static Entry swapped(Entry e) {
        return new Entry(e.account(), e.direction() == Direction.DEBIT ? Direction.CREDIT : Direction.DEBIT, e.amount());
    }

    @Test
    void swaps_every_side_and_keeps_accounts_and_amounts() {
        Transfer original = payout();
        Transfer reversal = new Reversal(original, ReversalReason.MISTAKE).toTransfer(TransferId.newId());
        List<Entry> expected = original.entries().stream().map(ReversalTest::swapped).toList();
        assertEquals(Set.copyOf(expected), Set.copyOf(reversal.entries()));
        assertEquals(original.entries().size(), reversal.entries().size());
    }

    @Test
    void points_at_the_original() {
        Transfer original = payout();
        Transfer reversal = new Reversal(original, ReversalReason.MISTAKE).toTransfer(TransferId.newId());
        assertEquals(new TransferLink(original.id(), LinkKind.REVERSES), reversal.link().orElseThrow());
        assertTrue(original.link().isEmpty());
    }

    @Test
    void a_reorg_reversal_carries_the_deposits_tx_hash() {
        Transfer reversal = new Reversal(deposit(), ReversalReason.REORG).toTransfer(TransferId.newId());
        assertEquals("0xa1", reversal.txHash().orElseThrow());
    }

    @Test
    void a_mistake_reversal_carries_no_tx_hash() {
        Transfer reversal = new Reversal(deposit(), ReversalReason.MISTAKE).toTransfer(TransferId.newId());
        assertTrue(reversal.txHash().isEmpty());
    }

    @Test
    void a_reorg_of_something_never_on_chain_is_refused() {
        Transfer credit = new MerchantCredit(a.n, a.creditsExpense, usdc("3.00")).toTransfer(TransferId.newId());
        assertThrows(IllegalArgumentException.class, () -> new Reversal(credit, ReversalReason.REORG));
    }

    @ParameterizedTest(name = "reversed by {0}")
    @EnumSource(ReversalReason.class)
    void a_reversal_is_never_reversed(ReversalReason reason) {
        Transfer mistake = new Reversal(payout(), ReversalReason.MISTAKE).toTransfer(TransferId.newId());
        Transfer reorg = new Reversal(deposit(), ReversalReason.REORG).toTransfer(TransferId.newId());
        for (Transfer r : List.of(mistake, reorg)) {
            assertThrows(IllegalArgumentException.class, () -> new Reversal(r, reason), r.type() + " reversed by " + reason);
        }
    }
}
