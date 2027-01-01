package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** The rule for spending company money, alone: spend and available are handed in. */
class CompanyMoneyTest {

    final TestLedger t = new TestLedger();
    final TestAccounts a = t.a;
    final CompanyMoney companyMoney = new CompanyMoney(Currency.USDC);

    static Transfer posted(Posting posting) {
        return posting.toTransfer(TransferId.newId());
    }

    private void assertReserved(Transfer transfer, String spend, String available) {
        CompanyReservation.Reserved reserved = assertInstanceOf(CompanyReservation.Reserved.class,
            companyMoney.reserve(transfer, usdc(spend), usdc(available)));
        assertEquals(new CompanyHold(transfer.id(), Currency.USDC, transfer.entries(), HoldStatus.ACTIVE), reserved.hold());
    }

    private void assertRefused(Transfer transfer, String spend, String available) {
        assertInstanceOf(CompanyReservation.Refused.class,
            companyMoney.reserve(transfer, usdc(spend), usdc(available)));
    }

    @Test
    void a_decision_may_spend_exactly_what_is_available_and_no_more() {
        assertReserved(posted(t.withdrawal("50")), "50", "50");
        assertRefused(posted(t.withdrawal("51")), "51", "50");   // break: no-check
    }

    @Test
    void a_decision_that_spends_nothing_is_never_refused_even_below_0() {
        assertReserved(posted(t.cover(a.m, "60")), "0", "-10");
        assertReserved(posted(t.transfer(a.n, a.m, "20")), "-2", "-10");
        assertRefused(posted(t.withdrawal("1")), "1", "-10");
    }

    @Test
    void a_fact_and_a_correction_are_never_refused() {
        // break: facts-checked
        Transfer deposit = posted(new Deposit(a.custody, a.m, a.fees, usdc("70"), usdc("0"), "0xh3"));
        assertReserved(posted(TestLedger.reorg(deposit)), "70", "50");
        assertReserved(posted(TestLedger.mistake(deposit)), "70", "50");
    }

    @Test
    void a_raise_has_nothing_to_reserve() {
        assertThrows(IllegalArgumentException.class,
            () -> companyMoney.reserve(posted(t.topUp("10")), usdc("0"), usdc("50")));
    }

    @Test
    void another_currency_is_refused_as_a_mistake() {
        Transfer withdrawal = posted(t.withdrawal("10"));
        assertThrows(IllegalArgumentException.class, () -> companyMoney.reserve(withdrawal, eurc("10"), usdc("50")));
        assertThrows(IllegalArgumentException.class, () -> companyMoney.reserve(withdrawal, usdc("10"), eurc("50")));
        assertThrows(IllegalArgumentException.class,
            () -> new CompanyMoney(Currency.EURC).reserve(withdrawal, eurc("10"), eurc("50")));
    }

    @Test
    void a_hold_is_needed_when_it_spends_or_credits_an_account_we_owe() {
        assertTrue(needsHold(t.withdrawal("20"), "20"));
        assertTrue(needsHold(t.credit(a.n, "10"), "10"));
        assertTrue(needsHold(t.cover(a.m, "60"), "0"), "spends 0, but credits M");   // break: no-hold-at-spend-0
        assertTrue(needsHold(t.transfer(a.n, a.m, "30"), "0"));
        assertTrue(needsHold(new UnidentifiedAssignment(a.unidentified, a.m, usdc("10")), "0"));
        assertFalse(needsHold(t.payout(a.n, "20", "2"), "-2"));
        assertFalse(needsHold(new MonthlyFee(a.n, a.fees, usdc("2")), "-2"));
        assertFalse(needsHold(TestLedger.mistake(posted(t.withdrawal("20"))), "-20"), "only raises custody");
    }

    private boolean needsHold(Posting posting, String spend) {
        return companyMoney.needsHold(posted(posting), a.all(), usdc(spend));
    }

    @Test
    void it_needs_a_currency() {
        assertThrows(NullPointerException.class, () -> new CompanyMoney(null));
    }
}
