package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    @Test
    void equal_when_amount_and_currency_are_equal() {
        assertEquals(usdc("10.00"), Money.ofMinor(10_000_000, Currency.USDC));
        assertNotEquals(usdc("10.00"), eurc("10.00"));
        assertNotSame(usdc("10.00"), usdc("10.00"));   // two objects, still equal: value object
    }

    @Test
    void currency_is_required() {
        assertThrows(NullPointerException.class, () -> Money.ofMinor(1, null));
    }

    @Test
    void adds_and_subtracts_in_one_currency() {
        assertEquals(usdc("150.25"), usdc("100.00").plus(usdc("50.25")));
        assertEquals(usdc("-1.50"), usdc("1.00").minus(usdc("2.50")));
        assertEquals(Money.zero(Currency.EURC), eurc("3").minus(eurc("3")));
    }

    @Test
    void negate_flips_the_sign_and_keeps_the_currency() {
        assertEquals(usdc("-100.50"), usdc("100.50").negate());
        assertEquals(usdc("100.50"), usdc("-100.50").negate());
        assertEquals(Money.zero(Currency.USDC), Money.zero(Currency.USDC).negate());
        assertEquals(eurc("-3.000001"), eurc("3.000001").negate());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.000001", "-0.000001", "100.50", "-100.50"})
    void negating_twice_returns_the_original(String amount) {
        var original = usdc(amount);
        assertEquals(original, original.negate().negate());
    }

    @Test
    void negating_long_min_value_throws_instead_of_wrapping() {
        Money min = Money.ofMinor(Long.MIN_VALUE, Currency.USDC);
        assertThrows(ArithmeticException.class, min::negate);

        // Long.MAX_VALUE has no such problem: -MAX_VALUE is representable.
        Money max = Money.ofMinor(Long.MAX_VALUE, Currency.USDC);
        assertEquals(Money.ofMinor(Long.MIN_VALUE + 1, Currency.USDC), max.negate());
    }

    @Test
    void refuses_to_mix_currencies() {
        var e = assertThrows(IllegalArgumentException.class, () -> usdc("1").plus(eurc("1")));
        assertTrue(e.getMessage().contains("currency mismatch"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> usdc("1").minus(eurc("1")));
    }

    @Test
    void overflow_throws_instead_of_wrapping() {
        Money max = Money.ofMinor(Long.MAX_VALUE, Currency.USDC);
        Money min = Money.ofMinor(Long.MIN_VALUE, Currency.USDC);
        Money one = Money.ofMinor(1, Currency.USDC);
        assertThrows(ArithmeticException.class, () -> max.plus(one));
        assertThrows(ArithmeticException.class, () -> min.minus(one));
    }

    @Test
    void compares_amounts_in_one_currency() {
        Money small = usdc("10.00");
        Money large = usdc("10.000001");

        assertTrue(large.greaterThan(small));
        assertFalse(small.greaterThan(large));
        assertFalse(small.greaterThan(small));

        assertTrue(small.lessThan(large));
        assertFalse(large.lessThan(small));
        assertFalse(small.lessThan(small));

        assertTrue(large.greaterThanOrEqual(small));
        assertTrue(small.greaterThanOrEqual(small));
        assertFalse(small.greaterThanOrEqual(large));

        assertTrue(small.lessThanOrEqual(large));
        assertTrue(small.lessThanOrEqual(small));
        assertFalse(large.lessThanOrEqual(small));
    }

    @Test
    void comparisons_work_with_negative_amounts_and_zero() {
        Money negative = usdc("-1.00");
        Money zero = Money.zero(Currency.USDC);
        Money positive = usdc("1.00");

        assertTrue(negative.lessThan(zero));
        assertTrue(zero.lessThan(positive));
        assertTrue(negative.lessThanOrEqual(zero));
        assertTrue(zero.greaterThanOrEqual(negative));
        assertTrue(positive.greaterThan(zero));
    }

    @Test
    void comparisons_compare_minor_units_not_the_written_scale() {
        // "10" and "10.00" both are 10_000_000 minor units.
        assertTrue(usdc("10").lessThanOrEqual(usdc("10.00")));
        assertTrue(usdc("10").greaterThanOrEqual(usdc("10.00")));
        assertFalse(usdc("10").greaterThan(usdc("10.00")));
        assertFalse(usdc("10").lessThan(usdc("10.00")));
    }

    @Test
    void comparisons_cover_the_full_long_range() {
        Money min = Money.ofMinor(Long.MIN_VALUE, Currency.USDC);
        Money max = Money.ofMinor(Long.MAX_VALUE, Currency.USDC);
        Money minusOne = Money.ofMinor(-1, Currency.USDC);
        Money plusOne = Money.ofMinor(1, Currency.USDC);

        assertTrue(min.lessThan(max));
        assertTrue(max.greaterThan(min));
        assertTrue(min.lessThan(minusOne));
        assertTrue(max.greaterThan(plusOne));
    }

    @Test
    void refuses_to_compare_different_currencies() {
        Money usd = usdc("1");
        Money eur = eurc("1");
        assertThrows(IllegalArgumentException.class, () -> usd.greaterThan(eur));
        assertThrows(IllegalArgumentException.class, () -> usd.lessThan(eur));
        assertThrows(IllegalArgumentException.class, () -> usd.greaterThanOrEqual(eur));
        assertThrows(IllegalArgumentException.class, () -> usd.lessThanOrEqual(eur));
    }

    @Test
    void refuses_to_compare_with_null() {
        Money usd = usdc("1");
        assertThrows(NullPointerException.class, () -> usd.greaterThan(null));
        assertThrows(NullPointerException.class, () -> usd.lessThan(null));
        assertThrows(NullPointerException.class, () -> usd.greaterThanOrEqual(null));
        assertThrows(NullPointerException.class, () -> usd.lessThanOrEqual(null));
    }

    @Test
    void sign_checks() {
        assertTrue(usdc("0.000001").isPositive());
        assertTrue(usdc("-0.000001").isNegative());
        assertTrue(Money.zero(Currency.USDC).isZero());
        assertFalse(Money.zero(Currency.USDC).isPositive());
        assertFalse(Money.zero(Currency.USDC).isNegative());
    }

    @Test
    void prints_currency_and_amount_with_its_scale() {
        assertEquals("USDC 100.000000", usdc("100").toString());
        assertEquals("USDC -1.500000", usdc("-1.5").toString());
        assertEquals("EURC 0.000000", Money.zero(Currency.EURC).toString());
        assertEquals("USDC 0.000001", Money.ofMinor(1, Currency.USDC).toString());
    }

    @ParameterizedTest
    @EnumSource(value = Currency.class, names = {"USDC", "EURC"}, mode = EnumSource.Mode.EXCLUDE)
    void fiat_scale_matches_ISO_4217(Currency c) {
        assertEquals(java.util.Currency.getInstance(c.name()).getDefaultFractionDigits(), c.scale());
    }
}
