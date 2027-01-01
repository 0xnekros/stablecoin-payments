package com._0xnekros.payments.ledger;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Domain service: what an account has and what it can spend. Pure: everything is handed in,
 * nothing is loaded or saved.
 */
final class Available {

    private Available() {
    }

    /** Sum of the account's entries in these transfers, positive on its normal side. */
    static Money balance(Account account, List<Transfer> transfers) {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(transfers, "transfers");
        Direction normalSide = account.purpose().normalSide();

        return transfers.stream()
            .flatMap(transfer -> transfer.entries().stream())
            .filter(entry -> entry.account().equals(account.id()))
            .map(entry -> entry.direction() == normalSide
                ? entry.amount()
                : entry.amount().negate())
            .reduce(Money.zero(account.currency()), Money::plus);
    }

    /** Sum of the account's ACTIVE holds whose transfer isn't among these transfers. */
    static Money holdsCounting(Account account, List<Hold> holds, List<Transfer> transfers) {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(holds, "holds");
        Objects.requireNonNull(transfers, "transfers");

        final Set<TransferId> posted = transfers.stream()
            .map(Transfer::id)
            .collect(Collectors.toSet());

        return holds.stream()
            .filter(hold -> hold.account().equals(account.id()))
            .filter(Hold::isActive)
            .filter(hold -> !posted.contains(hold.transferId()))
            .map(Hold::amount)
            .reduce(Money.zero(account.currency()), Money::plus);
    }

    /** balance − holdsCounting. */
    static Money of(Account account, List<Hold> holds, List<Transfer> transfers) {
        return balance(account, transfers).minus(holdsCounting(account, holds, transfers));
    }
}
