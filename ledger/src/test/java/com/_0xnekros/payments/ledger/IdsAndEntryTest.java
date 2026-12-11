package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T2. Given: make it pass. */
class IdsAndEntryTest {

    @Test
    void ids_are_value_objects() {
        UUID u = UUID.randomUUID();
        assertEquals(new AccountId(u), new AccountId(u));
        assertEquals(new TransferId(u), new TransferId(u));
        assertNotEquals(AccountId.newId(), AccountId.newId());
        assertNotEquals(TransferId.newId(), TransferId.newId());
    }

    @Test
    void ids_require_a_value() {
        assertThrows(NullPointerException.class, () -> new AccountId(null));
        assertThrows(NullPointerException.class, () -> new TransferId(null));
    }

    @Test
    void debit_and_credit_set_the_side() {
        AccountId a = AccountId.newId();
        assertEquals(Direction.DEBIT, Entry.debit(a, usdc("1")).direction());
        assertEquals(Direction.CREDIT, Entry.credit(a, usdc("1")).direction());
        assertEquals(a, Entry.credit(a, usdc("1")).account());
    }

    @Test
    void amount_must_be_positive() {
        AccountId a = AccountId.newId();
        var zero = assertThrows(IllegalArgumentException.class, () -> Entry.debit(a, usdc("0")));
        assertTrue(zero.getMessage().contains("positive"), zero.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Entry.credit(a, usdc("-5")));
    }

    @Test
    void every_field_is_required() {
        AccountId a = AccountId.newId();
        assertThrows(NullPointerException.class, () -> Entry.debit(null, usdc("1")));
        assertThrows(NullPointerException.class, () -> Entry.debit(a, null));
    }

    @Test
    void entry_references_the_account_by_id_not_by_object() {
        boolean holdsAccount = Arrays.stream(Entry.class.getDeclaredFields())
                .anyMatch(f -> f.getType() == Account.class);
        assertFalse(holdsAccount, "Entry must hold an AccountId, not an Account (another aggregate)");
    }
}
