package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Company money, what can be spent, and what one transfer spends: from balances, legs and holds only. */
class CompanyAvailableTest {

    final TestLedger t = new TestLedger();
    final TestAccounts a = t.a;

    static Transfer transfer(Posting posting) {
        return posting.toTransfer(TransferId.newId());
    }

    static CompanyHold hold(Transfer transfer) {
        return new CompanyHold(transfer.id(), Currency.USDC, transfer.entries(), HoldStatus.ACTIVE);
    }

    private void assertCompanyMoney(String expected) {
        assertEquals(usdc(expected), CompanyAvailable.of(Currency.USDC, a.all(), t.transfers.all()));
    }

    private void assertAvailable(String expected, CompanyHold... holds) {
        assertEquals(usdc(expected),
            CompanyAvailable.available(Currency.USDC, a.all(), List.of(holds), t.transfers.all()));
    }

    private void assertSpend(String expected, Transfer transfer, CompanyHold... holds) {
        assertEquals(usdc(expected), CompanyAvailable.spend(transfer, a.all(), List.of(holds), t.transfers.all()));
    }

    // ---- company money ----

    @Test
    void a_merchant_below_0_counts_as_0() {
        // break: no-clamp (it would be 110)
        t.start80_30_minus60();
        assertCompanyMoney("50");
        assertAvailable("50");
    }

    @Test
    void unidentified_money_is_owed_too() {
        t.start100_30_0();
        assertCompanyMoney("70");
        t.run(new UnidentifiedDeposit(a.custody, a.unidentified, usdc("12"), "0xu1"));
        assertCompanyMoney("70");
    }

    @Test
    void another_currency_is_not_counted() {
        t.start100_30_0();
        assertCompanyMoney("70");
        Account eurCustody = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.CUSTODY_WALLET);
        Account eurWallet = Account.open(AccountId.newId(), Currency.EURC, AccountPurpose.COMPANY_WALLET);
        List<Account> accounts = new ArrayList<>(a.all());
        accounts.addAll(List.of(eurCustody, eurWallet));
        List<Transfer> posted = new ArrayList<>(t.transfers.all());
        posted.add(transfer(new CustodyTopUp(eurCustody, eurWallet, eurc("5"))));
        assertEquals(usdc("70"), CompanyAvailable.of(Currency.USDC, accounts, posted));
        assertEquals(eurc("5"), CompanyAvailable.of(Currency.EURC, accounts, posted));
    }

    // ---- spend: each from its own start, no other holds ----

    @Test
    void spend_from_80_30_minus60() {
        t.start80_30_minus60();
        assertCompanyMoney("50");
        assertSpend("20", transfer(t.withdrawal("20")));
        assertSpend("10", transfer(t.credit(a.n, "10")));
        assertSpend("0", transfer(t.cover(a.m, "60")));
        assertSpend("1", transfer(t.cover(a.m, "61")));   // break: spend-by-type
        assertSpend("-2", transfer(t.payout(a.n, "20", "2")));
    }

    @Test
    void a_reorg_of_a_deposit_already_paid_out_spends_all_of_it() {
        Transfer h1 = t.start140_30_0();
        assertCompanyMoney("110");
        assertSpend("60", transfer(TestLedger.reorg(h1)));
    }

    @Test
    void a_mistake_reversal_spends_when_the_receiver_already_paid_the_money_out() {
        Transfer t9 = t.start50_0_0();
        assertCompanyMoney("50");
        assertSpend("30", transfer(TestLedger.mistake(t9)));
    }

    @Test
    void a_transfer_between_merchants_spends_0() {
        // break: decider-lowering-only (it would be 30)
        t.start100_50_30();
        assertCompanyMoney("20");
        assertSpend("0", transfer(t.transfer(a.n, a.m, "30")));
    }

    // ---- which holds count, and which of their legs ----

    @Test
    void a_hold_counts_until_its_transfer_is_posted_or_it_is_released() {
        t.start80_30_minus60();
        assertCompanyMoney("50");
        Transfer withdrawal = transfer(t.withdrawal("30"));
        CompanyHold released =
            new CompanyHold(withdrawal.id(), Currency.USDC, withdrawal.entries(), HoldStatus.RELEASED);
        assertAvailable("20", hold(withdrawal));   // break: active-hold-skipped
        assertAvailable("50", released);
        t.transfers.append(withdrawal);
        assertCompanyMoney("20");
        assertAvailable("20", hold(withdrawal));   // break: posted-hold-counted
    }

    @Test
    void lowering_legs_of_holds_are_added_before_the_clamp() {
        // break: stored-spend. Each cover of 60 alone spends 0; the second one makes M +60.
        t.start80_30_minus60();
        assertCompanyMoney("50");
        Transfer first = transfer(t.cover(a.m, "60"));
        Transfer second = transfer(t.cover(a.m, "60"));
        assertAvailable("50", hold(first));
        assertSpend("60", second, hold(first));
        assertAvailable("-10", hold(first), hold(second));
    }

    @Test
    void raising_legs_of_holds_are_not_added() {
        // break: others-all-legs (it would be 80)
        t.start200_120_30_minus60();
        assertCompanyMoney("50");
        assertAvailable("50", hold(transfer(t.transfer(a.n, a.m, "30"))));
    }

    @Test
    void its_own_hold_is_left_out_when_counting_what_a_transfer_spends() {
        t.start80_30_minus60();
        assertCompanyMoney("50");
        Transfer cover = transfer(t.cover(a.m, "60"));
        assertSpend("0", cover, hold(cover));
    }
}
