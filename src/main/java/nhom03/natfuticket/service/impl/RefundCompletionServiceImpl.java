package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.repository.TicketRepository;
import nhom03.natfuticket.service.RefundCompletionService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RefundCompletionServiceImpl implements RefundCompletionService {
    private final RefundRepository refunds;
    private final BookingRepository bookings;
    private final TicketRepository tickets;

    @Override
    @Transactional
    public void completeSuccessfulRefund(long refundId) {
        var refund = refunds.findWithReceipt(refundId).orElseThrow();
        if (!"SUCCEEDED".equals(refund.getStatus())) return;
        // Other automatic-refund reasons (late or duplicate payments) must not invalidate
        // an already valid booking. This use case changes booking/ticket state only for
        // an organizer cancelling the event.
        if (!"EVENT_CANCELLED".equals(refund.getReason())) return;

        long bookingId = refund.getPaymentReceipt().getBooking().getBookingId();
        bookings.markRefundedForCancelledEvent(bookingId);
        tickets.cancelForRefundedBooking(bookingId);
    }
}
