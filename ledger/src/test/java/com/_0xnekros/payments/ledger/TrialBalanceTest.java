package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** T6. Given: make it pass, then read ledger/build/trial-balance.txt. */
class TrialBalanceTest {

    final Account custody = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.CUSTODY_WALLET);
    final Account m1 = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account m2 = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account fees = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.FEE_REVENUE);

    List<Transfer> aDayOfDeposits() {
        return List.of(
                new Deposit(custody, m1, fees, usdc("100"), usdc("1"), "0xd1").toTransfer(TransferId.newId()),
                new Deposit(custody, m2, fees, usdc("250"), usdc("2.50"), "0xd2").toTransfer(TransferId.newId()),
                new Deposit(custody, m1, fees, usdc("40"), usdc("0.40"), "0xd3").toTransfer(TransferId.newId()));
    }

    @Test
    void normal_side_per_purpose() {
        assertEquals(Direction.DEBIT, AccountPurpose.CUSTODY_WALLET.normalSide());
        assertEquals(Direction.CREDIT, AccountPurpose.MERCHANT_PAYABLE.normalSide());
        assertEquals(Direction.CREDIT, AccountPurpose.FEE_REVENUE.normalSide());
    }

    @Test
    void a_day_of_deposits() throws IOException {
        TrialBalance tb = TrialBalance.of(aDayOfDeposits(), List.of(custody, m1, m2, fees));

        assertEquals(usdc("390"), tb.balance(custody.id()));
        assertEquals(usdc("138.60"), tb.balance(m1.id()));
        assertEquals(usdc("247.50"), tb.balance(m2.id()));
        assertEquals(usdc("3.90"), tb.balance(fees.id()));
        assertEquals(usdc("390"), tb.totalDebits(Currency.USDC));
        assertEquals(usdc("390"), tb.totalCredits(Currency.USDC));
        assertTrue(tb.balanced());

        Map<AccountId, String> names = new LinkedHashMap<>();
        names.put(custody.id(), "custody");
        names.put(m1.id(), "merchant-1");
        names.put(m2.id(), "merchant-2");
        names.put(fees.id(), "fees");
        String table = tb.render(names);
        System.out.println(table);
        Files.createDirectories(Path.of("build"));
        Files.writeString(Path.of("build", "trial-balance.txt"), table);
    }

    @Test
    void an_account_without_entries_has_a_zero_balance() {
        Account idle = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.MERCHANT_PAYABLE);
        TrialBalance tb = TrialBalance.of(aDayOfDeposits(), List.of(custody, m1, m2, fees, idle));
        assertEquals(Money.zero(Currency.EURC), tb.balance(idle.id()));
    }

    @Test
    void currencies_are_never_mixed() {
        Account eurCustody = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.CUSTODY_WALLET);
        Account eurMerchant = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.MERCHANT_PAYABLE);
        Account eurFees = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.FEE_REVENUE);
        List<Transfer> transfers = new java.util.ArrayList<>(aDayOfDeposits());
        transfers.add(new Deposit(eurCustody, eurMerchant, eurFees, eurc("80"), eurc("0.80"), "0xd4").toTransfer(TransferId.newId()));

        TrialBalance tb = TrialBalance.of(transfers,
                List.of(custody, m1, m2, fees, eurCustody, eurMerchant, eurFees));
        assertEquals(usdc("390"), tb.totalDebits(Currency.USDC));
        assertEquals(eurc("80"), tb.totalDebits(Currency.EURC));
        assertEquals(eurc("80"), tb.totalCredits(Currency.EURC));
        assertTrue(tb.balanced());
    }

    @Test
    void an_entry_for_an_unknown_account_is_an_error() {
        var e = assertThrows(IllegalArgumentException.class,
                () -> TrialBalance.of(aDayOfDeposits(), List.of(custody, m1, fees)));   // m2 missing
        assertTrue(e.getMessage().contains("unknown account"), e.getMessage());
    }
}
