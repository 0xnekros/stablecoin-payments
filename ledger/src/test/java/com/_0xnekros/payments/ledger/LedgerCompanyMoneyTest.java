package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Company money through the Ledger. Pending money that lowers what can be spent counts at once;
 * pending money that raises it waits for the post.
 * A race = a competing write right before a save, through InMemoryTreasury.beforeNextCheckedSave.
 * Balances are written custody, N, M, company money.
 */
class LedgerCompanyMoneyTest {

    final TestLedger t = new TestLedger();
    final Ledger ledger = t.ledger;
    final TestAccounts a = t.a;

    // ---- helpers ----

    private TransferId held(Posting posting) {
        TransferId id = TransferId.newId();
        held(id, posting);
        return id;
    }

    /** Reserved, whichever kind of hold it got. */
    private void held(TransferId id, Posting posting) {
        Reservation r = ledger.reserve(id, posting);
        assertFalse(r instanceof Reservation.Refused, () -> "expected a hold, got " + r);
    }

    private void refused(Posting posting) {
        refused(TransferId.newId(), posting);
    }

    private void refused(TransferId id, Posting posting) {
        assertInstanceOf(Reservation.Refused.class, ledger.reserve(id, posting));
    }

    private void postAndRelease(TransferId id, Posting posting) {
        ledger.post(id, posting);
        ledger.release(id);
    }

    private void assertCompanyAvailable(String expected) {
        assertEquals(usdc(expected), t.companyAvailable(), "company available");
    }

    private List<CompanyHold> companyHolds() {
        return t.treasury.activeHolds(Currency.USDC);
    }

    /** Exactly one ACTIVE company hold, for this id, with exactly the legs of its transfer. */
    private void assertOnlyCompanyHold(TransferId id, Posting posting) {
        assertEquals(
            List.of(new CompanyHold(id, Currency.USDC, posting.toTransfer(id).entries(), HoldStatus.ACTIVE)),
            companyHolds());
    }

    // ---- opening and reading ----

    @Test
    void company_money_is_opened_once_per_currency_and_starts_at_0() {
        InMemoryTreasury fresh = new InMemoryTreasury();
        InMemoryAccounts accounts = new InMemoryAccounts();
        Ledger other = new Ledger(accounts, new InMemoryTransfers(), fresh);
        other.open(new CompanyMoney(Currency.USDC));
        assertEquals(1, fresh.version(Currency.USDC));
        assertEquals(usdc("0"), other.companyMoney(Currency.USDC));
        assertEquals(usdc("0"), other.companyAvailable(Currency.USDC));
        assertThrows(IllegalStateException.class, () -> other.open(new CompanyMoney(Currency.USDC)));
    }

    @Test
    void a_ledger_needs_all_three_stores() {
        assertThrows(NullPointerException.class, () -> new Ledger(null, t.transfers, t.treasury));
        assertThrows(NullPointerException.class, () -> new Ledger(t.accounts, null, t.treasury));
        assertThrows(NullPointerException.class, () -> new Ledger(t.accounts, t.transfers, null));
    }

    // ---- clamp ----

    @Test
    void a_merchants_debt_is_not_money_the_company_can_withdraw() {
        // break: no-clamp (70 <= 110 would be allowed)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        assertCompanyAvailable("50");
        refused(t.withdrawal("70"));
        t.assertBooks("80", "30", "-60", "50");
    }

    @Test
    void covering_exactly_the_debt_is_allowed_and_spends_nothing() {
        // break: no-clamp (it would look like it spends 60). Here with all company money held.
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        held(t.withdrawal("50"));
        assertCompanyAvailable("0");
        t.run(t.cover(a.m, "60"));
        t.assertBooks("80", "30", "0", "50");
        assertCompanyAvailable("0");
    }

    // ---- spend comes from legs and balances, never from the type ----

    @Test
    void a_cover_larger_than_the_debt_spends_the_rest() {
        // break: spend-by-type (covers taken as 0 would be allowed, and end at -1)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        held(t.withdrawal("50"));
        assertCompanyAvailable("0");
        refused(t.cover(a.m, "61"));
        assertCompanyAvailable("0");
    }

    @Test
    void a_merchant_credit_spends_company_money() {
        // break: spend-by-type
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        refused(t.credit(a.n, "51"));
        Posting credit = t.credit(a.n, "10");
        TransferId id = held(credit);
        assertCompanyAvailable("40");
        postAndRelease(id, credit);
        t.assertBooks("80", "40", "-60", "40");
        assertCompanyAvailable("40");
    }

    // ---- only DECISIONs are checked ----

    @Test
    void a_withdrawal_larger_than_company_money_is_refused() {
        // break: no-check (it would end at -10)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        refused(t.withdrawal("60"));
        assertThrows(IllegalStateException.class, () -> t.run(t.withdrawal("60")));
        t.assertBooks("80", "30", "-60", "50");
        assertCompanyAvailable("50");
        assertTrue(companyHolds().isEmpty());
        assertEquals(version, t.treasuryVersion(), "a refusal writes nothing");
        t.run(t.withdrawal("50"));   // all of it, exactly
        t.assertBooks("30", "30", "-60", "0");
    }

    @Test
    void a_decision_that_spends_nothing_goes_through_below_0() {
        Transfer topUp = t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        t.run(TestLedger.mistake(topUp));   // a correction, never refused: 50 - 110
        t.assertBooks("-30", "30", "-60", "-60");
        refused(t.withdrawal("1"));
        t.run(t.cover(a.m, "60"));
        t.assertBooks("-30", "30", "0", "-60");
        t.run(t.transfer(a.n, a.m, "10"));
        t.assertBooks("-30", "20", "10", "-60");
    }

    // ---- facts and corrections are never refused ----

    @Test
    void a_reorg_goes_through_even_when_it_takes_company_money_below_0() {
        // break: facts-checked (custody would stay 80 while the chain has 10)
        Transfer h3 = t.start80_30_minus60_with_another_deposit_of_70();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        Posting reorg = TestLedger.reorg(h3);
        TransferId id = held(reorg);
        assertCompanyAvailable("-20");
        assertEquals(version + 1, t.treasuryVersion());
        assertEquals(0, t.treasury.conflicts());
        postAndRelease(id, reorg);
        t.assertBooks("10", "30", "-130", "-20");
    }

    @Test
    void a_correction_that_only_lowers_custody_gets_a_company_hold_unchecked() {
        // It debits no account we owe, so until now it had no hold at all.
        Transfer topUp = t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        Posting correction = TestLedger.mistake(topUp);
        TransferId id = TransferId.newId();
        assertInstanceOf(Reservation.CompanyReserved.class, ledger.reserve(id, correction));
        assertOnlyCompanyHold(id, correction);
        assertEquals(version + 1, t.treasuryVersion());
        assertCompanyAvailable("-60");
        postAndRelease(id, correction);
        t.assertBooks("-30", "30", "-60", "-60");
    }

    @Test
    void a_fact_never_conflicts_on_company_money() {
        Transfer h1 = t.start140_30_0();
        t.assertBooks("140", "30", "0", "110");
        // Would run before a checked save; a fact's save isn't checked.
        t.treasury.beforeNextCheckedSave(() -> fail("a fact's save must not be checked"));
        held(TestLedger.reorg(h1));
        assertEquals(0, t.treasury.conflicts());
    }

    // ---- a hold and a version bump, together ----

    @Test
    void of_two_withdrawals_at_the_same_time_the_second_decides_again() {
        // break: no-hold-no-bump (both would be allowed, and end at -20)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        Posting first = t.withdrawal("30");
        TransferId firstId = TransferId.newId();
        t.treasury.beforeNextCheckedSave(() -> held(firstId, first));
        refused(t.withdrawal("40"));
        assertEquals(1, t.treasury.conflicts());
        assertEquals(version + 1, t.treasuryVersion());
        assertOnlyCompanyHold(firstId, first);
        assertCompanyAvailable("20");
        postAndRelease(firstId, first);
        t.assertBooks("50", "30", "-60", "20");
    }

    @Test
    void of_two_withdrawals_that_both_fit_both_are_held_after_a_conflict() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        t.treasury.beforeNextCheckedSave(() -> held(t.withdrawal("30")));
        held(t.withdrawal("20"));
        assertEquals(1, t.treasury.conflicts());
        assertEquals(2, companyHolds().size());
        assertCompanyAvailable("0");
    }

    @Test
    void a_withdrawal_gives_up_after_3_retries_and_holds_nothing() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = TransferId.newId();
        conflictOnEverySave();
        assertThrows(StaleVersionException.class, () -> ledger.reserve(id, t.withdrawal("10")));
        assertEquals(4, t.treasury.conflicts(), "the first try and 3 retries");
        assertTrue(t.treasury.hold(id).isEmpty());
    }

    private void conflictOnEverySave() {
        t.treasury.beforeNextCheckedSave(() -> {
            t.treasury.bumpWithHold(CompanyHold.active(t.withdrawal("0.01").toTransfer(TransferId.newId())));
            conflictOnEverySave();
        });
    }

    // ---- what changes company money's version ----

    @Test
    void a_reorg_landing_before_a_withdrawals_save_makes_it_decide_again() {
        // break: hold-without-bump (the withdrawal would save, and end at -20)
        Transfer h1 = t.start140_30_0();
        t.assertBooks("140", "30", "0", "110");
        assertCompanyAvailable("110");
        long version = t.treasuryVersion();
        Posting reorg = TestLedger.reorg(h1);
        TransferId reorgId = TransferId.newId();
        t.treasury.beforeNextCheckedSave(() -> held(reorgId, reorg));
        refused(t.withdrawal("70"));
        assertEquals(1, t.treasury.conflicts());
        assertEquals(version + 1, t.treasuryVersion(), "the reorg's bump, and nothing from the refusal");
        postAndRelease(reorgId, reorg);
        t.assertBooks("80", "30", "-60", "50");
    }

    @Test
    void payouts_of_two_merchants_at_the_same_time_never_touch_company_moneys_version() {
        // break: payout-bumps
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        long version = t.treasuryVersion();
        Posting ofN = t.payout(a.n, "40");
        Posting ofM = t.payout(a.m, "30");
        TransferId n = TransferId.newId();
        TransferId m = TransferId.newId();
        t.accounts.beforeNextCheckedSave(() -> held(m, ofM));
        held(n, ofN);
        assertEquals(0, t.accounts.conflicts());
        assertEquals(0, t.treasury.conflicts());
        assertEquals(version, t.treasuryVersion());
        assertTrue(companyHolds().isEmpty());
        postAndRelease(n, ofN);
        postAndRelease(m, ofM);
        assertEquals(version, t.treasuryVersion());
        t.assertBooks("30", "10", "0", "20");
    }

    @Test
    void a_payout_landing_before_a_withdrawals_save_causes_no_conflict() {
        // break: payout-bumps
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        t.treasury.beforeNextCheckedSave(() -> t.run(t.payout(a.n, "40")));
        held(t.withdrawal("20"));
        assertEquals(0, t.treasury.conflicts());
        assertCompanyAvailable("0");
    }

    @Test
    void deposits_monthly_fees_posts_and_releases_leave_the_version_alone() {
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        long version = t.treasuryVersion();
        t.deposit(a.m, "10", "0xm2");
        t.run(t.topUp("5"));
        t.run(new MonthlyFee(a.n, a.fees, usdc("2")));
        assertEquals(version, t.treasuryVersion());
        t.assertBooks("115", "48", "40", "27");

        Posting withdrawal = t.withdrawal("20");
        TransferId id = held(withdrawal);
        assertEquals(version + 1, t.treasuryVersion(), "the hold");
        ledger.post(id, withdrawal);
        ledger.release(id);
        assertEquals(version + 1, t.treasuryVersion(), "neither the post nor the release");
    }

    @Test
    void company_money_in_another_currency_is_untouched() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasury.version(Currency.EURC);
        held(t.withdrawal("30"));
        assertEquals(version, t.treasury.version(Currency.EURC));
        assertEquals(Money.zero(Currency.EURC), ledger.companyAvailable(Currency.EURC));
    }

    // ---- which holds count ----

    @Test
    void a_held_withdrawal_counts_before_its_post() {
        // break: active-hold-skipped (40 would be allowed, and end at -20)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        held(t.withdrawal("30"));
        t.assertBooks("80", "30", "-60", "50");
        assertCompanyAvailable("20");
        refused(t.withdrawal("40"));
    }

    @Test
    void a_posted_withdrawal_is_not_counted_again_through_its_hold() {
        // break: posted-hold-counted (available would be -10, and 10 refused)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Posting withdrawal = t.withdrawal("30");
        TransferId id = held(withdrawal);
        ledger.post(id, withdrawal);          // not released yet
        assertEquals(1, companyHolds().size());
        t.assertBooks("50", "30", "-60", "20");
        assertCompanyAvailable("20");
        held(t.withdrawal("10"));
        assertCompanyAvailable("10");
    }

    @Test
    void a_released_withdrawal_gives_its_money_back() {
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransferId id = held(t.withdrawal("30"));
        assertCompanyAvailable("20");
        ledger.release(id);
        ledger.release(id);   // twice: nothing more happens
        assertCompanyAvailable("50");
        assertEquals(HoldStatus.RELEASED, t.treasury.hold(id).orElseThrow().status());
    }

    // ---- read order ----

    /** The real store, plus a write that lands right after the next all() was read. */
    private static final class TransfersWithWriteAfterRead implements Transfers {
        private final Transfers real;
        private Runnable afterNextAll;

        TransfersWithWriteAfterRead(Transfers real) {
            this.real = real;
        }

        @Override
        public List<Transfer> all() {
            List<Transfer> read = real.all();
            Runnable write = afterNextAll;
            afterNextAll = null;
            if (write != null) {
                write.run();
            }
            return read;
        }

        @Override
        public void append(Transfer transfer) {
            real.append(transfer);
        }

        @Override
        public boolean exists(TransferId id) {
            return real.exists(id);
        }

        @Override
        public Optional<Transfer> find(TransferId id) {
            return real.find(id);
        }
    }

    @Test
    void a_withdrawal_posted_and_released_between_the_reads_is_still_counted() {
        // break: transfers-before-holds. Read first, the transfers don't have the 30 yet; the hold is
        // gone by the time holds are read. It would be in neither, and 40 allowed.
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Posting withdrawal = t.withdrawal("30");
        TransferId id = held(withdrawal);
        TransfersWithWriteAfterRead transfers = new TransfersWithWriteAfterRead(t.transfers);
        Ledger other = new Ledger(t.accounts, transfers, t.treasury);

        transfers.afterNextAll = () -> postAndRelease(id, withdrawal);
        assertInstanceOf(Reservation.Refused.class, other.reserve(TransferId.newId(), t.withdrawal("40")));
        assertNull(transfers.afterNextAll, "the post did land between the reads");
        t.assertBooks("50", "30", "-60", "20");
    }

    @Test
    void company_available_reads_holds_before_transfers_too() {
        // break: transfers-before-holds, in the read (it would be 50)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Posting withdrawal = t.withdrawal("30");
        TransferId id = held(withdrawal);
        TransfersWithWriteAfterRead transfers = new TransfersWithWriteAfterRead(t.transfers);
        Ledger other = new Ledger(t.accounts, transfers, t.treasury);

        transfers.afterNextAll = () -> postAndRelease(id, withdrawal);
        assertEquals(usdc("20"), other.companyAvailable(Currency.USDC));
        assertNull(transfers.afterNextAll, "the post did land between the reads");
    }

    @Test
    void a_withdrawal_held_while_another_is_deciding_is_noticed_at_the_save() {
        // The version is read before everything else: read after the holds, it would hide this one.
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        TransfersWithWriteAfterRead transfers = new TransfersWithWriteAfterRead(t.transfers);
        Ledger other = new Ledger(t.accounts, transfers, t.treasury);

        transfers.afterNextAll = () -> held(t.withdrawal("30"));
        assertInstanceOf(Reservation.Refused.class, other.reserve(TransferId.newId(), t.withdrawal("40")));
        assertEquals(1, t.treasury.conflicts());
        assertCompanyAvailable("20");
    }

    // ---- a reorg holds both M and company money ----

    @Test
    void a_reorg_of_money_already_paid_out_holds_on_m_and_on_company_money() {
        // break: reorg-merchant-only (70 would be allowed, and end at -20)
        Transfer h1 = t.start140_30_0();
        t.assertBooks("140", "30", "0", "110");
        long mVersion = t.accounts.version(a.m.id());
        long version = t.treasuryVersion();
        Posting reorg = TestLedger.reorg(h1);
        TransferId id = TransferId.newId();
        Reservation.Reserved reserved = assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, reorg));

        assertEquals(Hold.active(id, a.m.id(), usdc("60")), reserved.hold());
        assertEquals(List.of(reserved.hold()), t.accounts.activeHolds(a.m.id()));
        assertOnlyCompanyHold(id, reorg);
        assertEquals(mVersion + 1, t.accounts.version(a.m.id()));
        assertEquals(version + 1, t.treasuryVersion());
        assertCompanyAvailable("50");

        refused(t.withdrawal("70"));
        postAndRelease(id, reorg);
        t.assertBooks("80", "30", "-60", "50");
        assertCompanyAvailable("50");
        assertTrue(companyHolds().isEmpty());
        assertTrue(t.accounts.activeHolds(a.m.id()).isEmpty());
    }

    @Test
    void a_reorg_of_money_the_merchant_still_has_needs_no_company_hold() {
        Transfer d = t.deposit(a.m, "50", "0xa1");
        t.assertBooks("50", "0", "50", "0");
        long version = t.treasuryVersion();
        TransferId id = TransferId.newId();
        assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, TestLedger.reorg(d)));
        assertTrue(t.treasury.hold(id).isEmpty());
        assertEquals(version, t.treasuryVersion());
    }

    // ---- every transfer that credits an owed account holds, even at spend 0 ----

    @Test
    void second_cover_at_the_same_time_is_refused_when_it_would_spend_more_than_available() {
        // breaks: no-hold-at-spend-0, stored-spend (both would post, and end at -10)
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        long version = t.treasuryVersion();
        Posting cover = t.cover(a.m, "60");
        TransferId first = TransferId.newId();
        t.treasury.beforeNextCheckedSave(() -> held(first, cover));
        refused(t.cover(a.m, "60"));
        assertEquals(1, t.treasury.conflicts());
        assertEquals(version + 1, t.treasuryVersion());
        assertOnlyCompanyHold(first, cover);
        assertCompanyAvailable("50");
        postAndRelease(first, cover);
        t.assertBooks("80", "30", "0", "50");
    }

    @Test
    void a_cover_that_spends_nothing_still_gets_a_company_hold() {
        // break: no-hold-at-spend-0
        t.start80_30_minus60();
        t.assertBooks("80", "30", "-60", "50");
        Posting cover = t.cover(a.m, "60");
        TransferId id = TransferId.newId();
        Reservation.CompanyReserved reserved =
            assertInstanceOf(Reservation.CompanyReserved.class, ledger.reserve(id, cover));
        assertOnlyCompanyHold(id, cover);
        assertEquals(companyHolds(), List.of(reserved.hold()));
    }

    @Test
    void an_unidentified_assignment_holds_on_both() {
        // break: no-hold-at-spend-0
        t.start100_30_0();
        t.assertBooks("100", "30", "0", "70");
        t.run(new UnidentifiedDeposit(a.custody, a.unidentified, usdc("12"), "0xu1"));
        Posting assignment = new UnidentifiedAssignment(a.unidentified, a.m, usdc("12"));
        TransferId id = TransferId.newId();
        assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, assignment));
        assertEquals(usdc("0"), t.available(a.unidentified));
        assertOnlyCompanyHold(id, assignment);
        assertCompanyAvailable("58");   // M +12 counts, unidentified −12 waits for the post
        postAndRelease(id, assignment);
        t.assertBooks("112", "30", "12", "70");
        assertCompanyAvailable("70");
    }

    @Test
    void a_mistake_reversal_that_credits_a_merchant_holds_on_both() {
        Transfer t9 = t.start50_0_0();
        t.assertBooks("50", "0", "0", "50");
        long version = t.treasuryVersion();
        Posting reversal = TestLedger.mistake(t9);
        TransferId id = TransferId.newId();
        Reservation.Reserved reserved = assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, reversal));
        assertEquals(Hold.active(id, a.n.id(), usdc("30")), reserved.hold());
        assertOnlyCompanyHold(id, reversal);
        assertEquals(version + 1, t.treasuryVersion());
        assertCompanyAvailable("20");
        postAndRelease(id, reversal);
        t.assertBooks("50", "-30", "30", "20");
        assertCompanyAvailable("20");
    }

    // ---- holds carry legs, counted by the principle ----

    @Test
    void a_transfer_between_merchants_is_allowed_with_little_company_money() {
        // break: decider-lowering-only (it would look like it spends 30 of the 20)
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        Posting transfer = t.transfer(a.n, a.m, "30");
        TransferId id = TransferId.newId();
        assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, transfer));
        assertOnlyCompanyHold(id, transfer);
        postAndRelease(id, transfer);
        t.assertBooks("100", "20", "60", "20");
        assertCompanyAvailable("20");
    }

    @Test
    void money_a_held_transfer_would_free_cant_be_spent_before_it_posts() {
        // break: others-all-legs (80 would be allowed, and end at -30 once the transfer is released)
        t.start200_120_30_minus60();
        t.assertBooks("200", "30", "-60", "50");
        assertEquals(usdc("120"), t.balance(a.k));
        Posting transfer = t.transfer(a.n, a.m, "30");
        TransferId id = held(transfer);
        assertEquals(usdc("0"), t.available(a.n));
        assertOnlyCompanyHold(id, transfer);
        assertCompanyAvailable("50");
        refused(t.withdrawal("80"));
        ledger.release(id);
        assertEquals(usdc("30"), t.available(a.n));
        assertCompanyAvailable("50");
        t.assertBooks("200", "30", "-60", "50");
    }

    // ---- two holds: decide both before writing either ----

    @Test
    void a_transfer_the_merchant_cant_pay_leaves_no_company_hold() {
        // break: write-before-deciding-both (available would drop to 40, and 50 be refused)
        t.start100_30_0();
        t.assertBooks("100", "30", "0", "70");
        held(t.payout(a.n, "30"));
        assertEquals(usdc("0"), t.available(a.n));
        long nVersion = t.accounts.version(a.n.id());
        long version = t.treasuryVersion();

        TransferId id = TransferId.newId();
        refused(id, t.transfer(a.n, a.m, "30"));
        assertTrue(t.accounts.hold(id).isEmpty());
        assertTrue(t.treasury.hold(id).isEmpty());
        assertEquals(nVersion, t.accounts.version(a.n.id()));
        assertEquals(version, t.treasuryVersion());
        assertCompanyAvailable("70");
        held(t.withdrawal("50"));
    }

    @Test
    void a_conflict_on_company_money_keeps_the_merchant_hold_and_finishes_the_rest() {
        // The merchant hold is written first; the retry finds it and goes on to the company part.
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        long nVersion = t.accounts.version(a.n.id());
        Posting transfer = t.transfer(a.n, a.m, "30");
        TransferId id = TransferId.newId();
        t.treasury.beforeNextCheckedSave(() -> {
            assertTrue(t.accounts.hold(id).isPresent(), "merchant hold first, then company hold");
            held(t.withdrawal("10"));
        });
        Reservation.Reserved reserved = assertInstanceOf(Reservation.Reserved.class, ledger.reserve(id, transfer));
        assertEquals(1, t.treasury.conflicts());
        assertEquals(List.of(reserved.hold()), t.accounts.activeHolds(a.n.id()));
        assertEquals(nVersion + 1, t.accounts.version(a.n.id()), "one merchant hold, written once");
        assertEquals(2, companyHolds().size());
        postAndRelease(id, transfer);
        t.assertBooks("100", "20", "60", "20");
        assertCompanyAvailable("10");
    }

    @Test
    void a_refusal_after_a_conflict_releases_only_the_hold_this_call_wrote() {
        // break: release-by-id-on-refusal. Between this call's two writes, another request takes the
        // same id on company money. The retry is refused: this call's merchant hold goes, the
        // other request's company hold stays.
        t.start100_50_30();
        t.assertBooks("100", "50", "30", "20");
        TransferId id = TransferId.newId();
        Posting others = t.withdrawal("10");
        t.treasury.beforeNextCheckedSave(() ->
            t.treasury.bumpWithHold(CompanyHold.active(others.toTransfer(id))));
        refused(id, t.transfer(a.n, a.m, "30"));
        assertEquals(1, t.treasury.conflicts());
        assertTrue(t.accounts.activeHolds(a.n.id()).isEmpty());
        assertEquals(usdc("50"), t.available(a.n));
        assertOnlyCompanyHold(id, others);
        assertCompanyAvailable("10");
    }
}
