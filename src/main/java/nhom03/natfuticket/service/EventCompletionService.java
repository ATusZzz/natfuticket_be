package nhom03.natfuticket.service;

import java.time.Instant;

public interface EventCompletionService {

    /**
     * Transitions eligible PUBLISHED events whose last non-cancelled show has ended
     * to COMPLETED and enqueues/dispatches payment-info reminders when applicable.
     *
     * @return number of events transitioned from PUBLISHED to COMPLETED
     */
    int completeEligibleEvents();

    /**
     * Deterministic overload accepting an explicit reference timestamp (useful for tests).
     */
    int completeEligibleEvents(Instant now);
}
