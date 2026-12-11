package com._0xnekros.payments.ledger;

/*
 * TODO(T5): the posting rule for a stablecoin deposit.
 *
 * A customer pays `gross` to a merchant. The coins arrive in our custody wallet. We keep `fee`
 * (calculated outside the ledger, handed in as Money) and owe the merchant the rest.
 *
 * Build deposit(...) so it returns a POSTED Transfer with exactly these entries:
 *     DEBIT   custody      gross
 *     CREDIT  merchant     gross - fee
 *     CREDIT  feeRevenue   fee          (leave this line out when fee is zero)
 *
 * Reject with IllegalArgumentException:
 *   - an account with the wrong purpose for its role       message contains "purpose"
 *   - any account or the fee in another currency than gross message contains "currency"
 *   - fee negative, or fee >= gross                         message contains "fee"
 *
 * The rule reads purpose and currency from the Account objects. Neither ever changes after
 * open(), so a value read now stays true at save time. Account STATUS can change (another
 * command can close the account in the meantime), so checking it here would protect nothing:
 * rule I6 "no posting to a closed account" is left to DM2 on purpose. A test pins that down.
 *
 * Check: ./gradlew :ledger:test --tests '*DepositPostingTest'
 */
public final class DepositPosting {

    private DepositPosting() {
    }

    public static Transfer deposit(
            final TransferId id,
            final Account custody,
            final Account merchant,
            final Account feeRevenue,
            final Money gross,
            final Money fee
    ) {
        if (
            custody.purpose() != AccountPurpose.CUSTODY_WALLET ||
            merchant.purpose() != AccountPurpose.MERCHANT_PAYABLE ||
            feeRevenue.purpose() != AccountPurpose.FEE_REVENUE
        ) {
            throw new IllegalArgumentException(
                "Account purpose is wrong. Custody account purpose = " + custody.purpose() + ". Merchant account purpose = " + merchant.purpose() + ". FeeRevenue account purpose = " + feeRevenue.purpose()
            );
        }

        if (
            custody.currency() != gross.currency() ||
            merchant.currency() != gross.currency() ||
            feeRevenue.currency() != gross.currency() ||
            fee.currency() != gross.currency()
        ) {
            throw new IllegalArgumentException("Every account and fee currency must equal gross currency");
        }

        if (fee.greaterThanOrEqual(gross) || fee.isNegative()) {
            throw new IllegalArgumentException("fee must be >= 0 and < gross: fee " + fee + ", gross " + gross);
        }

        final Transfer.Builder builder = Transfer.builder(id)
            .debit(custody.id(), gross)
            .credit(merchant.id(), gross.minus(fee));

        if (fee.isPositive()) {
            builder.credit(feeRevenue.id(), fee);
        }

        return builder.post();
    }
}
