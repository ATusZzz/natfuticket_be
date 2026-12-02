package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.repository.PaymentReceiptRepository;
import nhom03.natfuticket.service.EventRefundService;
import nhom03.natfuticket.service.RefundService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Service
@RequiredArgsConstructor
public class EventRefundServiceImpl implements EventRefundService {
    private final PaymentReceiptRepository receipts;
    private final RefundService refunds;
    private final RefundDispatchService dispatcher;
    private final CancellationEmailService cancellationEmails;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int requestRefundsForCancelledEvent(long eventId) {
        List<Long> refundIds =
                receipts.findRefundableForCancelledEvent(eventId).stream()
                        .map(receipt -> refunds.requestRefund(receipt, "EVENT_CANCELLED"))
                        .distinct()
                        .toList();

        refundIds.forEach(cancellationEmails::enqueue);

        if (!refundIds.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            refundIds.forEach(dispatcher::dispatch);
                            refundIds.forEach(cancellationEmails::dispatch);
                        }
                    });
        }
        return refundIds.size();
    }
}
