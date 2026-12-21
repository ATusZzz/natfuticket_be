package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.PaymentResult;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.Payment;
import nhom03.natfuticket.entity.PaymentReceipt;
import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.PaymentStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.PaymentReceiptRepository;
import nhom03.natfuticket.repository.PaymentRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.EmailService;
import nhom03.natfuticket.service.PaymentConfirmationService;
import nhom03.natfuticket.service.RefundService;
import nhom03.natfuticket.service.TicketReservationService;
import nhom03.natfuticket.service.TicketService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import nhom03.natfuticket.logging.TransactionLog;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentConfirmationServiceImpl implements PaymentConfirmationService {
    private final BookingRepository bookings;
    private final UserRepository users;
    private final EventRepository events;
    private final PaymentReceiptRepository receipts;
    private final PaymentRepository payments;
    private final TicketReservationService reservations;
    private final TicketService tickets;
    private final RefundService refunds;
    private final EmailService email;
    private final SePayConfig config;

    @Override
    @Transactional
    public PaymentResult confirmPayment(PaymentNotification n) {
        // Chống trùng, ghi nhận thanh toán và cấp vé trong cùng transaction.
        Long id =
                receipts.register(
                        n.provider(),
                        n.providerTransactionId(),
                        n.bankReference(),
                        config.getBankAccountId(),
                        n.accountNumber(),
                        n.paymentCode(),
                        n.amount(),
                        n.paidAt(),
                        n.rawPayload());
        if (id == null) {
            log.debug("Bỏ qua webhook đã xử lý reason=WEBHOOK_DUPLICATE");
            return new PaymentResult(null, null, false);
        }
        PaymentReceipt r = receipts.findById(id).orElseThrow();
        if (!config.getAccountNumber().equals(n.accountNumber())) return review(r, "WRONG_ACCOUNT");
        Long bookingId =
                n.paymentCode() == null
                        ? null
                        : bookings.findIdByPaymentCode(n.paymentCode()).orElse(null);
        if (bookingId == null) return review(r, "ORDER_NOT_FOUND");
        Booking b = lockBooking(bookingId, n.paymentCode());
        r.setBooking(b);
        if (b.getStatus() == BookingStatusEnum.CANCELLED
                && !"HOLD_EXPIRED".equals(b.getCancelReason()))
            return requireRefund(r, "ORDER_CANCELLED");
        if (n.amount().compareTo(b.getTotalAmount()) != 0) return review(r, "AMOUNT_MISMATCH");
        if (b.getStatus() == BookingStatusEnum.CONFIRMED
                || b.getStatus() == BookingStatusEnum.REFUNDED)
            return requireRefund(r, "DUPLICATE_PAYMENT");
        Instant now = Instant.parse(bookings.databaseTime());
        if (n.paidAt().isAfter(b.getExpiresAt())) {
            releaseIfPending(b, now);
            return requireRefund(r, "PAID_AFTER_EXPIRY");
        }
        if (!checkBookingEligibility(b, now)) {
            releaseIfPending(b, now);
            return requireRefund(r, "EVENT_UNAVAILABLE");
        }
        if (b.getStatus() == BookingStatusEnum.PENDING)
            reservations.convertHeldToSold(b.getBookingId());
        else if (!reservations.recoverExpiredReservation(b.getBookingId()))
            return requireRefund(r, "NO_STOCK_AFTER_EXPIRY");
        r.setPayment(saveSuccessfulPayment(b, n));
        r.setStatus("CONFIRMED");
        tickets.issueTickets(b);
        b.setStatus(BookingStatusEnum.CONFIRMED);
        b.setCancelReason(null);
        b.setCancelledAt(null);
        onPaymentCommitted(b.getBookingId(), id);
        return new PaymentResult(id, null, true);
    }

    private Booking lockBooking(long id, String code) {
        bookings.setLockTimeout();
        users.lockOwner(bookings.findAccountId(id));
        for (Long eventId : bookings.findEventIds(id).stream().distinct().sorted().toList())
            events.lockEvent(eventId);
        return bookings.findForPayment(code).orElseThrow();
    }

    private boolean checkBookingEligibility(Booking b, Instant now) {
        return b.getDetails().stream()
                .allMatch(
                        d -> {
                            Show s = d.getTicketType().getShow();
                            return s.getEvent().getStatus() == EventStatusEnum.PUBLISHED
                                    && s.getStatus() != ShowStatusEnum.CANCELLED
                                    && s.getStatus() != ShowStatusEnum.COMPLETED
                                    && s.getEndTime().isAfter(now);
                        });
    }

    private void releaseIfPending(Booking b, Instant now) {
        if (b.getStatus() == BookingStatusEnum.PENDING) {
            reservations.release(b.getBookingId(), "HOLD_EXPIRED", now);
            b.setStatus(BookingStatusEnum.CANCELLED);
            b.setCancelReason("HOLD_EXPIRED");
            b.setCancelledAt(now);
        }
    }

    private PaymentResult review(PaymentReceipt r, String reason) {
        r.setStatus("REVIEW_REQUIRED");
        r.setReviewReason(reason);
        Long receiptId = r.getReceiptId();
        Long bookingId = r.getBooking() == null ? null : r.getBooking().getBookingId();
        TransactionLog.afterCommit(() -> log.warn(
                "Thanh toán cần đối soát receiptId={} bookingId={} reason={}", receiptId, bookingId, reason));
        return new PaymentResult(r.getReceiptId(), null, false);
    }

    private PaymentResult requireRefund(PaymentReceipt r, String reason) {
        r.setStatus("REFUND_REQUIRED");
        r.setReviewReason(reason);
        Long receiptId = r.getReceiptId();
        Long refundId = refunds.requestRefund(r, reason);
        Long bookingId = r.getBooking() == null ? null : r.getBooking().getBookingId();
        TransactionLog.afterCommit(() -> log.warn(
                "Thanh toán cần hoàn tiền receiptId={} bookingId={} refundId={} reason={}",
                receiptId, bookingId, refundId, reason));
        return new PaymentResult(receiptId, refundId, false);
    }

    private Payment saveSuccessfulPayment(Booking b, PaymentNotification n) {
        Payment p = new Payment();
        p.setBooking(b);
        p.setTransactionCode("PAY" + UUID.randomUUID().toString().replace("-", "").toUpperCase());
        p.setPaymentMethod(n == null ? "FREE" : n.provider());
        p.setAmount(b.getTotalAmount());
        p.setStatus(PaymentStatusEnum.SUCCESS);
        p.setPaymentTime(n == null ? Instant.now() : n.paidAt());
        p.setGatewayTransactionId(
                n == null ? null : n.provider() + ":" + n.providerTransactionId());
        return payments.save(p);
    }

    @Override
    @Transactional
    public void confirmFreeBooking(long id) {
        Booking b = bookings.findById(id).orElseThrow();
        if (b.getTotalAmount().signum() != 0 || b.getStatus() != BookingStatusEnum.PENDING) return;
        reservations.convertHeldToSold(id);
        saveSuccessfulPayment(b, null);
        tickets.issueTickets(b);
        b.setStatus(BookingStatusEnum.CONFIRMED);
        onPaymentCommitted(id, null);
    }

    private void onPaymentCommitted(long id, Long receiptId) {
        TransactionLog.afterCommit(() -> {
            log.info("Đã xác nhận đơn và cấp vé bookingId={} receiptId={}", id, receiptId);
            try {
                email.sendPaymentConfirmationAsync(id);
            } catch (Exception ex) {
                log.error("Không thể bắt đầu gửi email xác nhận bookingId={} errorType={}",
                        id, ex.getClass().getSimpleName());
                bookings.saveEmailResult(id, "FAILED", "EMAIL", "Chưa thể bắt đầu gửi email.");
            }
        });
    }
}
