package com._0xnekros.payments.ledger;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/*
 * TODO(T6): a trial balance over posted transfers. A read: it checks nothing at write time
 * and draws no aggregate boundary.
 *
 * Build:
 *   - of(transfers, accounts): an entry whose account is not in `accounts`
 *       -> IllegalArgumentException, message contains "unknown account"
 *   - balance(AccountId): on the account's normal side, so a normal balance is positive.
 *       normal side DEBIT:  debits - credits
 *       normal side CREDIT: credits - debits
 *     An account with no entries has a zero balance in its own currency
 *   - totalDebits(Currency), totalCredits(Currency): over all entries, per currency
 *   - balanced(): for every currency, total debits = total credits
 *   - render(names): a readable table, one row per account in the order `accounts` was given,
 *     then one totals line per currency. Format is yours; the test writes it to
 *     ledger/build/trial-balance.txt
 *
 * Check: ./gradlew :ledger:test --tests '*TrialBalanceTest'
 */
public final class TrialBalance {

    private TrialBalance() {
    }

    public static TrialBalance of(Collection<Transfer> transfers, List<Account> accounts) {
        throw new UnsupportedOperationException("TODO(T6)");
    }

    public Money balance(AccountId account) {
        throw new UnsupportedOperationException("TODO(T6)");
    }

    public Money totalDebits(Currency currency) {
        throw new UnsupportedOperationException("TODO(T6)");
    }

    public Money totalCredits(Currency currency) {
        throw new UnsupportedOperationException("TODO(T6)");
    }

    public boolean balanced() {
        throw new UnsupportedOperationException("TODO(T6)");
    }

    public String render(Map<AccountId, String> names) {
        throw new UnsupportedOperationException("TODO(T6)");
    }
}
