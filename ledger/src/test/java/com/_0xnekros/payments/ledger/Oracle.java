package com._0xnekros.payments.ledger;

import java.util.Collection;
import java.util.List;

/**
 * Company money, written a second time from its definition: Σ custody − Σ max(owed, 0).
 * Shares nothing with the production calculation, so the two can be checked against each other.
 */
final class Oracle {

    private Oracle() {
    }

    static Money companyMoney(Currency currency, Collection<Account> accounts, List<Transfer> posted) {
        return fromEntries(currency, accounts, posted.stream().flatMap(t -> t.entries().stream()).toList());
    }

    static Money fromEntries(Currency currency, Collection<Account> accounts, List<Entry> entries) {
        long total = 0;
        for (Account account : accounts) {
            if (account.currency() != currency) {
                continue;
            }
            long debits = 0;
            long credits = 0;
            for (Entry entry : entries) {
                if (entry.account().equals(account.id())) {
                    if (entry.direction() == Direction.DEBIT) debits += entry.amount().minor();
                    else credits += entry.amount().minor();
                }
            }
            total += switch (account.purpose()) {
                case CUSTODY_WALLET -> debits - credits;
                case MERCHANT_PAYABLE, UNIDENTIFIED_PAYABLE -> -Math.max(credits - debits, 0);
                case FEE_REVENUE, COMPANY_WALLET, MERCHANT_CREDITS_EXPENSE -> 0;
            };
        }
        return Money.ofMinor(total, currency);
    }
}
