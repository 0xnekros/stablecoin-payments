package com._0xnekros.payments.ledger;

import java.util.Optional;
import java.util.Set;

/*
 * DM2-lab: the only class the DM2-lab tests call. YOURS: the setup script creates it once and
 * never overwrites it. Wire each method to your own design; the tests don't assume one.
 *
 * Rules for this file:
 *   - Keep the method names and parameter types: the given tests and Steps call them.
 *   - You may narrow a return type (Object -> your sealed posting interface) once it exists.
 *   - It lives in test sources on purpose. The in-memory stores in here are scaffolding for the
 *     races; DM3.2 replaces them with a repository port and an in-memory adapter in main.
 *     Domain logic (posting rules, guards, the hold, available, company money, checks) goes in
 *     main, package-private. This class only loads, calls your code, and saves.
 *
 * The chart, opened in the constructor, all USDC. Tests name accounts by these strings:
 *
 *   custody           the wallet we hold stablecoins in for merchants      asset
 *   M, N              two merchants: what we owe each                       liability
 *   unidentified      money that arrived, owner not known yet               liability
 *   fees              our fee revenue                                       revenue
 *   company_wallet    our own wallet, outside custody                       asset
 *   credits_expense   what we give merchants out of our pocket              expense
 *
 * Every method below throws until its task is done. Run one task's tests at a time:
 *   ./gradlew :ledger:test --tests '*PostingRulesTest'     T7
 *   ./gradlew :ledger:test --tests '*MerchantGuardTest' --tests '*ClosingTest'     T8
 *   ./gradlew :ledger:test --tests '*CompanyMoneyTest'     T9
 *   ./gradlew :ledger:test --tests '*DetectingChecksTest'  T10
 */
final class Dm2Support {

    Dm2Support() {
        // TODO(T7): open the chart above
    }

    AccountId id(String name) {
        throw todo("T7");
    }

    // ===== T7: posting rules. No store and no guard: build the posting, turn it into a Transfer. =====
    // Each returns YOUR posting (one record per flow). Throw IllegalArgumentException for an
    // account in the wrong role, here or in toTransfer.

    /** Gross arrives on chain for a known merchant; fee taken out of it. */
    Object deposit(String merchant, Money gross, Money fee, String txHash) {
        throw todo("T7");
    }

    /** Money arrives on chain and we can't tell whose it is. */
    Object unidentifiedDeposit(Money gross, String txHash) {
        throw todo("T7");
    }

    /** We move our own money from company_wallet into custody. */
    Object ownMoneyIn(Money amount) {
        throw todo("T7");
    }

    /** The merchant sends amount to an outside address; fee charged on top. */
    Object payout(String merchant, Money amount, Money fee) {
        throw todo("T7");
    }

    /** One merchant pays another inside the platform. */
    Object transfer(String from, String to, Money amount) {
        throw todo("T7");
    }

    Object monthlyFee(String merchant, Money fee) {
        throw todo("T7");
    }

    /** We found out whose the unidentified money is. */
    Object assignUnidentified(String to, Money amount) {
        throw todo("T7");
    }

    /** Our own money leaves custody for company_wallet. */
    Object feeWithdrawal(Money amount) {
        throw todo("T7");
    }

    /** We give a merchant money out of our pocket (downtime, goodwill). */
    Object merchantCredit(String merchant, Money amount) {
        throw todo("T7");
    }

    /** A merchant is below 0 and we pay the difference. */
    Object coverDebt(String merchant, Money amount) {
        throw todo("T7");
    }

    /** Undo a posted transfer: REORG = the chain dropped it (a fact), MISTAKE = we booked it wrong. */
    Object reversal(Transfer original, Dm2.Reason reason) {
        throw todo("T7");
    }

    /** Your posting rule. */
    Transfer toTransfer(Object posting, TransferId id) {
        throw todo("T7");
    }

    /** Your sealed interface, e.g. Posting.class. */
    Class<?> postingType() {
        throw todo("T7");
    }

    Dm2.Group group(Transfer t) {
        throw todo("T7");
    }

    /** The type the transfer stores, as text (DEPOSIT, PAYOUT, ...). */
    String type(Transfer t) {
        throw todo("T7");
    }

    /** The tx hash it carries as evidence, if any. */
    Optional<String> evidence(Transfer t) {
        throw todo("T7");
    }

    /** The transfer this one reverses, if it's a reversal. */
    Optional<TransferId> reverses(Transfer t) {
        throw todo("T7");
    }

    // ===== T8: the merchant guard. A store, and every posting in steps. =====
    // Each step is its own "commit": save, post and release must each work if the process
    // stops right after it. A posting that has nothing to do in a step does nothing there.

    /** Load what the decision reads and decide. Saves NOTHING. */
    Dm2.Decision decide(Object posting) {
        throw todo("T8");
    }

    /** Step 1. Throws Dm2.StaleVersion if something the decision read has changed since it was loaded. */
    void save(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** Step 2. */
    void post(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** Step 3. Calling it twice changes nothing. */
    void release(Dm2.Staged staged) {
        throw todo("T8");
    }

    /** A posted transfer, by id. */
    Transfer transfer(TransferId id) {
        throw todo("T8");
    }

    /** Computed from posted entries, positive on the account's normal side. */
    Money balance(String name) {
        throw todo("T8");
    }

    Money available(String name) {
        throw todo("T8");
    }

    String status(String name) {
        throw todo("T8");
    }

    /** OPEN -> CLOSING. Runs at once: load, change, save. */
    void startClosing(String name) {
        throw todo("T8");
    }

    /** CLOSING -> CLOSED, or IllegalStateException if not allowed. Runs at once. */
    void finishClosing(String name) {
        throw todo("T8");
    }

    // ===== T9 =====

    /** custody minus what we owe, as your company-money rule counts it. */
    Money companyMoney() {
        throw todo("T9");
    }

    // ===== T10 =====

    /**
     * The "admin endpoint" from T3 (17 Dec): posts without deciding, holding or checking.
     * Only the T10 tests call it, to make damage your detecting checks must find.
     */
    void postUnguarded(Object posting) {
        throw todo("T10");
    }

    /** Codes of the detecting checks that fire right now, e.g. Set.of("A", "B"). */
    Set<String> findings() {
        throw todo("T10");
    }

    private static UnsupportedOperationException todo(String task) {
        return new UnsupportedOperationException("TODO(" + task + "): Dm2Support");
    }
}
