package com._0xnekros.payments.ledger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One open account per purpose, all USDC, plus two more merchants and one EURC merchant. */
final class TestAccounts {

    final Account custody = open(Currency.USDC, AccountPurpose.CUSTODY_WALLET);
    final Account m = open(Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account n = open(Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account k = open(Currency.USDC, AccountPurpose.MERCHANT_PAYABLE);
    final Account unidentified = open(Currency.USDC, AccountPurpose.UNIDENTIFIED_PAYABLE);
    final Account fees = open(Currency.USDC, AccountPurpose.FEE_REVENUE);
    final Account companyWallet = open(Currency.USDC, AccountPurpose.COMPANY_WALLET);
    final Account creditsExpense = open(Currency.USDC, AccountPurpose.MERCHANT_CREDITS_EXPENSE);
    final Account eurMerchant = open(Currency.EURC, AccountPurpose.MERCHANT_PAYABLE);

    private final Map<AccountId, String> names = new HashMap<>();

    TestAccounts() {
        names.put(custody.id(), "custody");
        names.put(m.id(), "M");
        names.put(n.id(), "N");
        names.put(k.id(), "K");
        names.put(unidentified.id(), "unidentified");
        names.put(fees.id(), "fees");
        names.put(companyWallet.id(), "company_wallet");
        names.put(creditsExpense.id(), "credits_expense");
        names.put(eurMerchant.id(), "eur_merchant");
    }

    List<Account> all() {
        return List.of(custody, m, n, k, unidentified, fees, companyWallet, creditsExpense, eurMerchant);
    }

    /** "D M 30.50" style, for readable failure messages. */
    String show(Entry e) {
        return (e.direction() == Direction.DEBIT ? "D " : "C ") + names.getOrDefault(e.account(), "?") + " " + e.amount();
    }

    private static Account open(Currency currency, AccountPurpose purpose) {
        return Account.open(AccountId.newId(), currency, purpose);
    }
}
