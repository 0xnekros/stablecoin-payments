package com._0xnekros.payments.ledger;

import java.util.Objects;

/** What Account.reserve answers: a hold, or a refusal with its reason. */
sealed interface Reservation permits Reservation.Reserved, Reservation.CompanyReserved, Reservation.Refused {

    record Reserved(Hold hold) implements Reservation {
        public Reserved {
            Objects.requireNonNull(hold, "hold");
        }
    }

    /** For a transfer that needs only a company hold. Account.reserve never returns it, Ledger.reserve does. */
    record CompanyReserved(CompanyHold hold) implements Reservation {
    }

    record Refused(String reason) implements Reservation {
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
