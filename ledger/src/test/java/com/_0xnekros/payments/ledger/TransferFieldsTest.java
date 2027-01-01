package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Rules a Transfer checks on its own fields, whatever built it: a posting today, a database row
 * tomorrow. Every type's rules are pinned here, so a new type fails until someone decides them.
 */
class TransferFieldsTest {

    final TestAccounts a = new TestAccounts();

    static final Set<TransferType> HASH_REQUIRED =
        EnumSet.of(TransferType.DEPOSIT, TransferType.UNIDENTIFIED_DEPOSIT, TransferType.REORG_REVERSAL);
    static final Set<TransferType> REVERSES_LINK_REQUIRED =
        EnumSet.of(TransferType.REORG_REVERSAL, TransferType.MISTAKE_REVERSAL);
    static final Set<TransferType> PINNED = EnumSet.of(
        TransferType.DEPOSIT, TransferType.UNIDENTIFIED_DEPOSIT, TransferType.CUSTODY_TOP_UP, TransferType.PAYOUT,
        TransferType.MERCHANT_TRANSFER, TransferType.MONTHLY_FEE, TransferType.UNIDENTIFIED_ASSIGNMENT,
        TransferType.FEE_WITHDRAWAL, TransferType.MERCHANT_CREDIT, TransferType.DEBT_COVER,
        TransferType.REORG_REVERSAL, TransferType.MISTAKE_REVERSAL);

    /** A balanced two-line transfer; the accounts don't matter to these rules. */
    Transfer.Builder builder(TransferType type) {
        return Transfer.builder(TransferId.newId()).type(type)
            .debit(a.custody.id(), usdc("1")).credit(a.companyWallet.id(), usdc("1"));
    }

    TransferLink reverses() {
        return new TransferLink(TransferId.newId(), LinkKind.REVERSES);
    }

    @Test
    void every_type_has_its_field_rules_pinned() {
        Set<TransferType> unpinned = EnumSet.allOf(TransferType.class);
        unpinned.removeAll(PINNED);
        assertTrue(unpinned.isEmpty(), "decide the hash and link rules for " + unpinned + " and add them here");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TransferType.class)
    void a_tx_hash_is_required_exactly_where_pinned(TransferType type) {
        Transfer.Builder b = builder(type);
        if (REVERSES_LINK_REQUIRED.contains(type)) {
            b.link(reverses());
        }
        if (HASH_REQUIRED.contains(type)) {
            assertThrows(IllegalArgumentException.class, b::post, type + " without a tx hash");
        } else {
            assertDoesNotThrow(b::post, type + " without a tx hash");
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TransferType.class)
    void a_reverses_link_exactly_on_reversals(TransferType type) {
        if (REVERSES_LINK_REQUIRED.contains(type)) {
            Transfer.Builder without = builder(type).txHash("0xa1");
            assertThrows(IllegalArgumentException.class, without::post, type + " without a link");
            Transfer.Builder with = builder(type).txHash("0xa1").link(reverses());
            assertDoesNotThrow(with::post);
        } else {
            Transfer.Builder with = builder(type).txHash("0xa1").link(reverses());
            assertThrows(IllegalArgumentException.class, with::post, type + " with a REVERSES link");
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(TransferType.class)
    void a_replaces_link_is_refused_for_now(TransferType type) {
        // REPLACES belongs to the re-post flow, which doesn't exist yet (21 Dec, Q4)
        Transfer.Builder b = builder(type).txHash("0xa1").link(new TransferLink(TransferId.newId(), LinkKind.REPLACES));
        assertThrows(IllegalArgumentException.class, b::post);
    }

    @Test
    void a_blank_tx_hash_is_refused() {
        assertThrows(IllegalArgumentException.class, () -> builder(TransferType.DEPOSIT).txHash("  "));
    }

    @Test
    void a_transfer_needs_a_type() {
        Transfer.Builder b = Transfer.builder(TransferId.newId())
            .debit(a.custody.id(), usdc("1")).credit(a.companyWallet.id(), usdc("1"));
        assertThrows(IllegalStateException.class, b::post);
    }

    // ---- stored codes (21 Dec, Q2): separate from the constant name, unique, read back exactly ----

    @Test
    void transfer_type_codes_are_unique_and_read_back() {
        Set<String> seen = new HashSet<>();
        for (TransferType t : TransferType.values()) {
            assertTrue(seen.add(t.value()), "two types store " + t.value());
            assertEquals(t, TransferType.fromValue(t.value()));
        }
        assertThrows(IllegalArgumentException.class, () -> TransferType.fromValue("no_such_type"));
    }

    @Test
    void account_purpose_codes_are_unique_and_read_back() {
        Set<String> seen = new HashSet<>();
        for (AccountPurpose p : AccountPurpose.values()) {
            assertTrue(seen.add(p.code()), "two purposes store " + p.code());
            assertEquals(p, AccountPurpose.fromValue(p.code()));
        }
        assertThrows(IllegalArgumentException.class, () -> AccountPurpose.fromValue("no_such_purpose"));
    }

    @Test
    void link_kind_codes_are_unique_and_read_back() {
        Set<String> seen = new HashSet<>();
        for (LinkKind k : LinkKind.values()) {
            assertTrue(seen.add(k.value()), "two kinds store " + k.value());
            assertEquals(k, LinkKind.fromValue(k.value()));
        }
        assertThrows(IllegalArgumentException.class, () -> LinkKind.fromValue("no_such_kind"));
    }
}
