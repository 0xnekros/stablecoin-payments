package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Transfer.sameAs: a retried request has the same type, entries, tx hash and link. One difference is enough. */
class TransferSameAsTest {

    final TestAccounts a = new TestAccounts();
    final TransferId id = TransferId.newId();

    Transfer deposit(String amount, String txHash) {
        return new Deposit(a.custody, a.m, a.fees, usdc(amount), usdc("0"), txHash).toTransfer(id);
    }

    Transfer transfer(TransferType type) {
        return Transfer.builder(id).type(type).debit(a.m.id(), usdc("5")).credit(a.fees.id(), usdc("5")).post();
    }

    @Test
    void the_same_request_built_twice_is_the_same() {
        assertTrue(deposit("50", "0xa1").sameAs(deposit("50", "0xa1")));
        Transfer d = deposit("50", "0xa1");
        assertTrue(new Reversal(d, ReversalReason.REORG).toTransfer(id)
            .sameAs(new Reversal(d, ReversalReason.REORG).toTransfer(id)));
    }

    @Test
    void another_amount_is_not_the_same() {
        assertFalse(deposit("50", "0xa1").sameAs(deposit("40", "0xa1")));
    }

    @Test
    void another_tx_hash_is_not_the_same() {
        assertFalse(deposit("50", "0xa1").sameAs(deposit("50", "0xa2")));
    }

    @Test
    void another_type_is_not_the_same() {
        assertFalse(transfer(TransferType.MONTHLY_FEE).sameAs(transfer(TransferType.PAYOUT)));
    }

    @Test
    void another_link_is_not_the_same() {
        // two identical transfers, each reversed: only the link tells the reversals apart
        Posting toN = new MerchantTransfer(a.m, a.n, usdc("30"));
        Transfer first = new Reversal(toN.toTransfer(TransferId.newId()), ReversalReason.MISTAKE).toTransfer(id);
        Transfer second = new Reversal(toN.toTransfer(TransferId.newId()), ReversalReason.MISTAKE).toTransfer(id);
        assertEquals(first.entries(), second.entries());
        assertFalse(first.sameAs(second));
    }
}
