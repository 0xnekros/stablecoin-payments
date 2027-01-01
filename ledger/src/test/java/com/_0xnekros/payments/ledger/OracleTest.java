package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The oracle first: it must give every starting value and every "after" value of the T9 cases.
 * "After" transfers are built straight from their postings, with no guard: many of them are
 * what would happen if a rule were broken.
 */
class OracleTest {

    final TestLedger t = new TestLedger();
    final TestAccounts a = t.a;

    /** Company money once these are posted on top of the start. */
    private void assertAfter(String expected, Posting... postings) {
        List<Transfer> posted = new ArrayList<>(t.transfers.all());
        for (Posting posting : postings) {
            posted.add(posting.toTransfer(TransferId.newId()));
        }
        assertEquals(usdc(expected), Oracle.companyMoney(Currency.USDC, a.all(), posted));
    }

    @Test
    void nothing_posted_is_0() {
        assertAfter("0");
    }

    @Test
    void from_80_30_minus60() {
        t.start80_30_minus60();
        assertAfter("50");
        assertAfter("-20", t.withdrawal("70"));
        assertAfter("-10", t.withdrawal("60"));
        assertAfter("20", t.withdrawal("30"));
        assertAfter("30", t.withdrawal("20"));
        assertAfter("40", t.credit(a.n, "10"));
        assertAfter("50", t.cover(a.m, "60"));
        assertAfter("49", t.cover(a.m, "61"));
        assertAfter("52", t.payout(a.n, "20", "2"));
        assertAfter("-1", t.withdrawal("50"), t.cover(a.m, "61"));
        assertAfter("-20", t.withdrawal("30"), t.withdrawal("40"));
        assertAfter("-10", t.withdrawal("30"), t.withdrawal("30"));
        assertAfter("-10", t.cover(a.m, "60"), t.cover(a.m, "60"));
    }

    @Test
    void from_80_30_minus60_with_another_deposit_of_70() {
        Transfer h3 = t.start80_30_minus60_with_another_deposit_of_70();
        assertAfter("50");
        assertAfter("-20", TestLedger.reorg(h3));
    }

    @Test
    void from_140_30_0() {
        Transfer h1 = t.start140_30_0();
        assertAfter("110");
        assertAfter("50", TestLedger.reorg(h1));
        assertAfter("-20", t.withdrawal("70"), TestLedger.reorg(h1));
    }

    @Test
    void from_100_50_30() {
        t.start100_50_30();
        assertAfter("20");
        assertAfter("20", t.transfer(a.n, a.m, "30"));
    }

    @Test
    void from_100_30_0() {
        t.start100_30_0();
        assertAfter("70");
    }

    @Test
    void from_150_80_50() {
        Transfer h2 = t.start150_80_50();
        assertAfter("20");
        assertAfter("20", TestLedger.reorg(h2));
        assertAfter("-30", TestLedger.reorg(h2), t.payout(a.m, "50"));
    }

    @Test
    void from_200_120_30_minus60() {
        t.start200_120_30_minus60();
        assertAfter("50");
        assertAfter("80", t.transfer(a.n, a.m, "30"));
        assertAfter("-30", t.withdrawal("80"));
    }

    @Test
    void from_50_0_0() {
        Transfer t9 = t.start50_0_0();
        assertAfter("50");
        assertAfter("20", TestLedger.mistake(t9));
    }

    @Test
    void from_m_balance_50() {
        t.deposit(a.m, "50", "0xa1");
        assertAfter("0");
    }
}
