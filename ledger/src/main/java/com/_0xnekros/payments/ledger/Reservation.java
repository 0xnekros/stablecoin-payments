package com._0xnekros.payments.ledger;

import java.util.Objects;

/** What Account.reserve answers: a hold, or a refusal with its reason. */
sealed interface Reservation permits Reservation.Reserved, Reservation.Refused {

    record Reserved(Hold hold) implements Reservation {
        public Reserved {
            Objects.requireNonNull(hold, "hold");
        }
    }

    record Refused(String reason) implements Reservation {
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
