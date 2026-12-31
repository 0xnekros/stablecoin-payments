package com._0xnekros.payments.ledger;

/** What CompanyMoney.reserve answers: a company hold, or a refusal with its reason. */
sealed interface CompanyReservation permits CompanyReservation.Reserved, CompanyReservation.Refused {

    record Reserved(CompanyHold hold) implements CompanyReservation {
    }

    record Refused(String reason) implements CompanyReservation {
    }
}
