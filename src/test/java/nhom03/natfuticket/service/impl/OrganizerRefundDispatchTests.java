package nhom03.natfuticket.service.impl;

import java.util.List;
import nhom03.natfuticket.entity.PaymentReceipt;
import nhom03.natfuticket.repository.PaymentReceiptRepository;
import nhom03.natfuticket.service.RefundService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** UC 35: external refund and notification dispatch occurs only after commit. */
@ExtendWith(MockitoExtension.class)
class OrganizerRefundDispatchTests {
    @Mock PaymentReceiptRepository receipts;
    @Mock RefundService refunds;
    @Mock RefundDispatchService dispatcher;
    @Mock CancellationEmailService emails;
    @InjectMocks EventRefundServiceImpl service;

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void duplicateRefundIdsAreEnqueuedOnceAndDispatchedAfterCommit() {
        PaymentReceipt first = new PaymentReceipt(), second = new PaymentReceipt();
        when(receipts.findRefundableForCancelledEvent(11L)).thenReturn(List.of(first, second));
        when(refunds.requestRefund(first, "EVENT_CANCELLED")).thenReturn(91L);
        when(refunds.requestRefund(second, "EVENT_CANCELLED")).thenReturn(91L);
        TransactionSynchronizationManager.initSynchronization();
        assertEquals(1, service.requestRefundsForCancelledEvent(11L));
        verify(emails).enqueue(91L);
        verifyNoInteractions(dispatcher);
        verify(emails, never()).dispatch(91L);
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
        verify(dispatcher).dispatch(91L);
        verify(emails).dispatch(91L);
    }

    @Test
    void noEligibleReceiptsSchedulesNothing() {
        when(receipts.findRefundableForCancelledEvent(11L)).thenReturn(List.of());
        TransactionSynchronizationManager.initSynchronization();
        assertEquals(0, service.requestRefundsForCancelledEvent(11L));
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verifyNoInteractions(refunds, dispatcher, emails);
    }

    @Test
    void rollbackDoesNotRunAfterCommitCallback() {
        PaymentReceipt receipt = new PaymentReceipt();
        when(receipts.findRefundableForCancelledEvent(11L)).thenReturn(List.of(receipt));
        when(refunds.requestRefund(receipt, "EVENT_CANCELLED")).thenReturn(91L);
        TransactionSynchronizationManager.initSynchronization();
        service.requestRefundsForCancelledEvent(11L);
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(1));
        verifyNoInteractions(dispatcher);
        verify(emails, never()).dispatch(91L);
    }
}
