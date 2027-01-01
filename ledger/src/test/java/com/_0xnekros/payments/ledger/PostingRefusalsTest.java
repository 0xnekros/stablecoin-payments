package com._0xnekros.payments.ledger;

import static com._0xnekros.payments.ledger.Amounts.eurc;
import static com._0xnekros.payments.ledger.Amounts.usdc;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A posting that would book the wrong thing can't be built. One line per thing that can go wrong:
 * an account in the wrong role, the wrong currency, an amount that isn't positive, a fee out of
 * bounds, a missing tx hash. Each run gets fresh accounts.
 */
class PostingRefusalsTest {

    final TestAccounts a = new TestAccounts();

    record Bad(String name, Consumer<TestAccounts> build) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Bad bad(String name, Consumer<TestAccounts> build) {
        return new Bad(name, build);
    }

    static Stream<Bad> refused() {
        return Stream.of(
            // wrong role: one per account parameter
            bad("deposit: custody is fees", a -> new Deposit(a.fees, a.m, a.fees, usdc("10"), usdc("0"), "0x1")),
            bad("deposit: merchant is unidentified", a -> new Deposit(a.custody, a.unidentified, a.fees, usdc("10"), usdc("0"), "0x1")),
            bad("deposit: fee revenue is custody", a -> new Deposit(a.custody, a.m, a.custody, usdc("10"), usdc("0"), "0x1")),
            bad("unidentified deposit: custody is company wallet", a -> new UnidentifiedDeposit(a.companyWallet, a.unidentified, usdc("10"), "0x1")),
            bad("unidentified deposit: unidentified is M", a -> new UnidentifiedDeposit(a.custody, a.m, usdc("10"), "0x1")),
            bad("top-up: custody is company wallet", a -> new CustodyTopUp(a.companyWallet, a.companyWallet, usdc("10"))),
            bad("top-up: company wallet is custody", a -> new CustodyTopUp(a.custody, a.custody, usdc("10"))),
            bad("payout: merchant is fees", a -> new Payout(a.fees, a.custody, a.fees, usdc("10"), usdc("0"))),
            bad("payout: custody is company wallet", a -> new Payout(a.m, a.companyWallet, a.fees, usdc("10"), usdc("0"))),
            bad("payout: fee revenue is credits expense", a -> new Payout(a.m, a.custody, a.creditsExpense, usdc("10"), usdc("0"))),
            bad("transfer: from is unidentified", a -> new MerchantTransfer(a.unidentified, a.n, usdc("10"))),
            bad("transfer: to is fees", a -> new MerchantTransfer(a.m, a.fees, usdc("10"))),
            bad("monthly fee: merchant is custody", a -> new MonthlyFee(a.custody, a.fees, usdc("10"))),
            bad("monthly fee: fee revenue is M", a -> new MonthlyFee(a.m, a.n, usdc("10"))),
            bad("assignment: unidentified is M", a -> new UnidentifiedAssignment(a.m, a.n, usdc("10"))),
            bad("assignment: merchant is unidentified", a -> new UnidentifiedAssignment(a.unidentified, a.unidentified, usdc("10"))),
            bad("fee withdrawal: company wallet is fees", a -> new FeeWithdrawal(a.fees, a.custody, usdc("10"))),
            bad("fee withdrawal: custody is company wallet", a -> new FeeWithdrawal(a.companyWallet, a.companyWallet, usdc("10"))),
            bad("merchant credit: merchant is custody", a -> new MerchantCredit(a.custody, a.creditsExpense, usdc("10"))),
            bad("merchant credit: expense is fees", a -> new MerchantCredit(a.n, a.fees, usdc("10"))),
            bad("debt cover: merchant is unidentified", a -> new DebtCover(a.unidentified, a.creditsExpense, usdc("10"))),
            bad("debt cover: expense is company wallet", a -> new DebtCover(a.m, a.companyWallet, usdc("10"))),

            // currency: an amount in EURC against USDC accounts, and a EURC account in a USDC posting
            bad("deposit in EURC", a -> new Deposit(a.custody, a.m, a.fees, eurc("10"), eurc("0"), "0x1")),
            bad("deposit to a EURC merchant", a -> new Deposit(a.custody, a.eurMerchant, a.fees, usdc("10"), usdc("0"), "0x1")),
            bad("deposit: fee in EURC", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), eurc("1"), "0x1")),
            bad("unidentified deposit in EURC", a -> new UnidentifiedDeposit(a.custody, a.unidentified, eurc("10"), "0x1")),
            bad("top-up in EURC", a -> new CustodyTopUp(a.custody, a.companyWallet, eurc("10"))),
            bad("payout from a EURC merchant", a -> new Payout(a.eurMerchant, a.custody, a.fees, usdc("10"), usdc("0"))),
            bad("payout: fee in EURC", a -> new Payout(a.m, a.custody, a.fees, usdc("10"), eurc("1"))),
            bad("transfer to a EURC merchant", a -> new MerchantTransfer(a.m, a.eurMerchant, usdc("10"))),
            bad("monthly fee in EURC", a -> new MonthlyFee(a.m, a.fees, eurc("10"))),
            bad("assignment to a EURC merchant", a -> new UnidentifiedAssignment(a.unidentified, a.eurMerchant, usdc("10"))),
            bad("fee withdrawal in EURC", a -> new FeeWithdrawal(a.companyWallet, a.custody, eurc("10"))),
            bad("merchant credit to a EURC merchant", a -> new MerchantCredit(a.eurMerchant, a.creditsExpense, usdc("10"))),
            bad("debt cover in EURC", a -> new DebtCover(a.m, a.creditsExpense, eurc("10"))),

            // amounts
            bad("deposit: gross 0", a -> new Deposit(a.custody, a.m, a.fees, usdc("0"), usdc("0"), "0x1")),
            bad("deposit: fee below 0", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("-1"), "0x1")),
            bad("deposit: fee equal to gross", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("10"), "0x1")),
            bad("deposit: fee above gross", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("11"), "0x1")),
            bad("unidentified deposit: gross 0", a -> new UnidentifiedDeposit(a.custody, a.unidentified, usdc("0"), "0x1")),
            bad("top-up: 0", a -> new CustodyTopUp(a.custody, a.companyWallet, usdc("0"))),
            bad("payout: amount 0", a -> new Payout(a.m, a.custody, a.fees, usdc("0"), usdc("1"))),
            bad("payout: amount below 0", a -> new Payout(a.m, a.custody, a.fees, usdc("-10"), usdc("0"))),
            bad("payout: fee below 0", a -> new Payout(a.m, a.custody, a.fees, usdc("10"), usdc("-1"))),
            bad("transfer: 0", a -> new MerchantTransfer(a.m, a.n, usdc("0"))),
            bad("monthly fee: 0", a -> new MonthlyFee(a.m, a.fees, usdc("0"))),
            bad("assignment: 0", a -> new UnidentifiedAssignment(a.unidentified, a.n, usdc("0"))),
            bad("fee withdrawal: 0", a -> new FeeWithdrawal(a.companyWallet, a.custody, usdc("0"))),
            bad("merchant credit: below 0", a -> new MerchantCredit(a.n, a.creditsExpense, usdc("-3"))),
            bad("debt cover: 0", a -> new DebtCover(a.m, a.creditsExpense, usdc("0"))),

            // tx hash
            bad("deposit: blank tx hash", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("0"), " ")),
            bad("unidentified deposit: blank tx hash", a -> new UnidentifiedDeposit(a.custody, a.unidentified, usdc("10"), ""))
        );
    }

    static Stream<Bad> missingHash() {
        return Stream.of(
            bad("deposit", a -> new Deposit(a.custody, a.m, a.fees, usdc("10"), usdc("0"), null)),
            bad("unidentified deposit", a -> new UnidentifiedDeposit(a.custody, a.unidentified, usdc("10"), null))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refused")
    void refused_with_IllegalArgumentException(Bad b) {
        assertThrows(IllegalArgumentException.class, () -> b.build().accept(a));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingHash")
    void a_missing_tx_hash_is_refused(Bad b) {
        assertThrows(NullPointerException.class, () -> b.build().accept(a));
    }
}
