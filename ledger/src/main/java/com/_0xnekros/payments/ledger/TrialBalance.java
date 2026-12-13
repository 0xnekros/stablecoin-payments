package com._0xnekros.payments.ledger;

import java.util.*;

public final class TrialBalance {
    private final List<Account> accounts;
    private final Map<AccountId, Money> debits = new HashMap<>();
    private final Map<AccountId, Money> credits = new HashMap<>();
    private final Map<Currency, Money> totalDebits = new EnumMap<>(Currency.class);
    private final Map<Currency, Money> totalCredits = new EnumMap<>(Currency.class);
    private final Map<AccountId, Account> byId = new HashMap<>();

    private TrialBalance(List<Account> accounts) {
        this.accounts = List.copyOf(accounts);
        this.accounts.forEach(a -> byId.put(a.id(), a));
    }

    public static TrialBalance of(Collection<Transfer> transfers, List<Account> accounts) {
        TrialBalance tb = new TrialBalance(accounts);
        for (Transfer t : transfers) {
            for (Entry e : t.entries()) {
                if (!tb.byId.containsKey(e.account())) {
                    throw new IllegalArgumentException(
                        "unknown account " + e.account().value() + " in transfer " + t.id().value()
                    );
                }
                boolean debit = e.direction() == Direction.DEBIT;
                (debit ? tb.debits : tb.credits).merge(e.account(), e.amount(), Money::plus);
                (debit ? tb.totalDebits : tb.totalCredits).merge(e.amount().currency(), e.amount(), Money::plus);
            }
        }
        return tb;
    }

    public Money balance(AccountId account) {
        Account a = byId.get(account);
        if (a == null) {
            throw new IllegalArgumentException("unknown account " + account.value());
        }
        Money zero = Money.zero(a.currency());
        Money d = debits.getOrDefault(account, zero);
        Money c = credits.getOrDefault(account, zero);
        return a.purpose().normalSide() == Direction.DEBIT ? d.minus(c) : c.minus(d);
    }

    public Money totalDebits(Currency currency) {
        return totalDebits.getOrDefault(currency, Money.zero(currency));
    }

    public Money totalCredits(Currency currency) {
        return totalCredits.getOrDefault(currency, Money.zero(currency));
    }

    public boolean balanced() {
        for (Currency c : Currency.values()) {
            if (!totalDebits(c).equals(totalCredits(c))) {
                return false;
            }
        }
        return true;
    }

    public String render(Map<AccountId, String> names) {
        StringBuilder sb = new StringBuilder(
            String.format("%-12s %-17s %-7s %20s%n", "account", "purpose", "normal", "balance")
        );
        for (Account a : accounts) {
            sb.append(String.format("%-12s %-17s %-7s %20s%n", names.getOrDefault(a.id(), a.id().value().toString()),
                a.purpose(), a.purpose().normalSide(), balance(a.id())));
        }
        for (Currency c : Currency.values()) {
            if (totalDebits.containsKey(c) || totalCredits.containsKey(c)) {
                sb.append(String.format("%s  debits %s  credits %s  %s%n", c, totalDebits(c), totalCredits(c),
                    totalDebits(c).equals(totalCredits(c)) ? "balanced" : "NOT BALANCED"));
            }
        }
        return sb.toString();
    }
}
