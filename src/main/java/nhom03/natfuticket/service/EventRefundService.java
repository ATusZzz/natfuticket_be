package nhom03.natfuticket.service;

/** Creates and starts refunds caused by an organizer cancelling an event. */
public interface EventRefundService {
    int requestRefundsForCancelledEvent(long eventId);
}
