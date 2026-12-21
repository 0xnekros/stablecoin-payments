package com._0xnekros.payments.ledger;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * DM2-lab, given. The happy path of any posting, built only from your four steps in Dm2Support:
 * decide -> save -> post -> release. Tests use it to set the scene; the race tests call the steps
 * one by one instead. Re-running the setup script rewrites this file.
 */
final class Steps {

    private Steps() {
    }

    /** All four steps. Throws if the decision refuses. Returns the posted transfer. */
    static Transfer run(Dm2Support s, Object posting) {
        Dm2.Decision d = s.decide(posting);
        if (d instanceof Dm2.Refused r) {
            throw new IllegalStateException("refused: " + r.reason());
        }
        Dm2.Staged st = (Dm2.Staged) d;
        s.save(st);
        s.post(st);
        s.release(st);
        return s.transfer(st.transferId());
    }

    /** Like run, but on StaleVersion it loads and decides again, at most 3 times. */
    static Transfer runRetrying(Dm2Support s, Object posting) {
        for (int attempt = 1; ; attempt++) {
            try {
                return run(s, posting);
            } catch (Dm2.StaleVersion e) {
                if (attempt == 3) {
                    throw e;
                }
            }
        }
    }

    static Dm2.Staged staged(Dm2.Decision d) {
        return assertInstanceOf(Dm2.Staged.class, d, "expected a yes from the decision, got " + d);
    }

    static Dm2.Refused refused(Dm2.Decision d) {
        return assertInstanceOf(Dm2.Refused.class, d, "expected a refusal, got " + d);
    }
}
