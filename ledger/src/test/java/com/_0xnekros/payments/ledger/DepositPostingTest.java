package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.HashSet;

import org.junit.jupiter.api.Test;

/**
 * T5. Given: make it pass.
 */
class DepositPostingTest {

    final Account custody = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.CUSTODY_WALLET);
    final Account merchant = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account fees = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.FEE_REVENUE);

    static String messageOf(Runnable r) {
        return assertThrows(IllegalArgumentException.class, r::run).getMessage();
    }

    /**
     * Compares account, side and amount only, so adding an identity to Entry (ADR 12) won't break this.
     */
    record Line(AccountId account, Direction direction, Money amount) {
        static Line of(Entry e) {
            return new Line(e.account(), e.direction(), e.amount());
        }
    }

    static Set<Line> lines(List<Entry> entries) {
        Set<Line> out = new HashSet<>();
        entries.forEach(e -> out.add(Line.of(e)));
        return out;
    }

    static Set<Line> lines(Entry... entries) {
        return lines(List.of(entries));
    }

    @Test
    void gross_to_custody_net_to_merchant_fee_to_revenue() {
        Transfer t = DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("100"), usdc("1"));
        assertEquals(TransferStatus.POSTED, t.status());
        assertEquals(lines(
            Entry.debit(custody.id(), usdc("100")),
            Entry.credit(merchant.id(), usdc("99")),
            Entry.credit(fees.id(), usdc("1"))), lines(t.entries()));
        assertEquals(3, t.entries().size());
    }

    @Test
    void zero_fee_means_no_revenue_line() {
        Transfer t = DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("40"), usdc("0"));
        assertEquals(lines(
            Entry.debit(custody.id(), usdc("40")),
            Entry.credit(merchant.id(), usdc("40"))), lines(t.entries()));
        assertEquals(2, t.entries().size());
    }

    @Test
    void each_role_needs_the_right_purpose() {
        String swapped = messageOf(() -> DepositPosting.deposit(TransferId.newId(), custody, fees, merchant, usdc("100"), usdc("1")));
        assertTrue(swapped.contains("purpose"), swapped);
        String wallet = messageOf(() -> DepositPosting.deposit(TransferId.newId(), merchant, merchant, fees, usdc("100"), usdc("1")));
        assertTrue(wallet.contains("purpose"), wallet);
    }

    @Test
    void one_currency_throughout() {
        Account eurMerchant = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.MERCHANT_PAYABLE);
        String acc = messageOf(() -> DepositPosting.deposit(TransferId.newId(), custody, eurMerchant, fees, usdc("100"), usdc("1")));
        assertTrue(acc.contains("currency"), acc);
        String fee = messageOf(() -> DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("100"), eurc("1")));
        assertTrue(fee.contains("currency"), fee);
    }

    @Test
    void fee_must_be_between_zero_and_gross() {
        String all = messageOf(() -> DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("10"), usdc("10")));
        assertTrue(all.contains("fee"), all);
        String negative = messageOf(() -> DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("10"), usdc("-1")));
        assertTrue(negative.contains("fee"), negative);
    }

    /**
     * Pins down a known gap. Rule I6 ("no posting to a closed account") reads Account.status,
     * which another command can change between this read and the save, so a check here would
     * protect nothing. DM2 decides where I6 lives; then this test flips.
     */
    @Test
    void I6_closed_account_is_NOT_checked_here_yet() {
        merchant.close();
        Transfer t = DepositPosting.deposit(TransferId.newId(), custody, merchant, fees, usdc("5"), usdc("0"));
        assertEquals(TransferStatus.POSTED, t.status());
    }

    @Test
    void transfer_gets_the_id_it_was_given() {
        TransferId id = TransferId.newId();
        assertEquals(id, DepositPosting.deposit(id, custody, merchant, fees, usdc("100"), usdc("1")).id());
    }
}
