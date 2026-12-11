package com._0xnekros.payments.ledger;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** T4. Given: make it pass. */
class AccountTest {

    @Test
    void opens_with_its_fixed_facts_and_status_OPEN() {
        AccountId id = AccountId.newId();
        Account acc = Account.open(id, Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
        assertEquals(id, acc.id());
        assertEquals(Currency.USDC, acc.currency());
        assertEquals(AccountPurpose.MERCHANT_PAYABLE, acc.purpose());
        assertEquals(AccountStatus.OPEN, acc.status());
    }

    @Test
    void every_fact_is_required() {
        assertThrows(NullPointerException.class, () -> Account.open(null, Currency.USDC, AccountPurpose.FEE_REVENUE));
        assertThrows(NullPointerException.class, () -> Account.open(AccountId.newId(), null, AccountPurpose.FEE_REVENUE));
        assertThrows(NullPointerException.class, () -> Account.open(AccountId.newId(), Currency.USDC, null));
    }

    @Test
    void status_rules_live_in_the_enum() {
        assertTrue(AccountStatus.OPEN.canMoveTo(AccountStatus.CLOSED));
        assertFalse(AccountStatus.CLOSED.canMoveTo(AccountStatus.OPEN));
        assertFalse(AccountStatus.OPEN.canMoveTo(AccountStatus.OPEN));
        assertFalse(AccountStatus.CLOSED.canMoveTo(AccountStatus.CLOSED));
    }

    @Test
    void closes_once() {
        Account acc = Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
        acc.close();
        assertEquals(AccountStatus.CLOSED, acc.status());
        assertThrows(IllegalStateException.class, acc::close);
    }

    @Test
    void equal_by_id_whatever_the_status() {
        AccountId id = AccountId.newId();
        Account a = Account.open(id, Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
        Account b = Account.open(id, Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
        b.close();
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, Account.open(AccountId.newId(), Currency.USDC, AccountPurpose.MERCHANT_PAYABLE));
    }

    @Test
    void has_no_balance_and_no_entries_yet() {
        Field[] fields = Account.class.getDeclaredFields();
        for (Field f : fields) {
            assertNotEquals(Money.class, f.getType(), "balance waits for DM2: " + f.getName());
            assertFalse(f.getName().toLowerCase().contains("balance"), "balance waits for DM2: " + f.getName());
            assertFalse(Collection.class.isAssignableFrom(f.getType()) || Map.class.isAssignableFrom(f.getType()),
                    "no unbounded collection inside Account (DM1.4): " + f.getName());
        }
        assertTrue(Arrays.stream(fields).anyMatch(f -> f.getType() == AccountStatus.class), "status field");
    }
}
