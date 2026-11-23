package nhom03.natfuticket.service;

/** Applies local booking and ticket state only after SePay has confirmed a refund. */
public interface RefundCompletionService {
    void completeSuccessfulRefund(long refundId);
}
