package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.*;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.*;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

class PaymentConfirmationServiceTests {
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final EventRepository events = mock(EventRepository.class);
    private final PaymentReceiptRepository receipts = mock(PaymentReceiptRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final TicketReservationService reservations = mock(TicketReservationService.class);
    private final TicketService tickets = mock(TicketService.class);
    private final RefundService refunds = mock(RefundService.class);
    private final EmailService email = mock(EmailService.class);
    private final SePayConfig config = mock(SePayConfig.class);
    private final PaymentConfirmationServiceImpl service =
            new PaymentConfirmationServiceImpl(
                    bookings,
                    users,
                    events,
                    receipts,
                    payments,
                    reservations,
                    tickets,
                    refunds,
                    email,
                    config);
    private Booking booking;
    private PaymentReceipt receipt;
    private Instant now;

    @BeforeEach
    void setup() {
        now = Instant.now();
        booking = PaymentTestFixtures.booking();
        receipt = new PaymentReceipt();
        receipt.setReceiptId(3L);
        when(config.getAccountNumber()).thenReturn("merchant");
        when(config.getBankAccountId()).thenReturn("merchant-id");
        when(receipts.register(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(3L);
        when(receipts.findById(3L)).thenReturn(Optional.of(receipt));
        when(bookings.findIdByPaymentCode(booking.getPaymentCode())).thenReturn(Optional.of(7L));
        when(bookings.findAccountId(7L)).thenReturn(4L);
        when(bookings.findEventIds(7L)).thenReturn(List.of(2L, 1L, 2L));
        when(bookings.findForPayment(booking.getPaymentCode())).thenReturn(Optional.of(booking));
        when(bookings.findById(7L)).thenReturn(Optional.of(booking));
        when(bookings.databaseTime()).thenReturn(now.toString());
        when(payments.save(any())).thenAnswer(i -> i.getArgument(0));
        when(refunds.requestRefund(any(), any())).thenReturn(9L);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    private PaymentNotification notification(
            BigDecimal amount, Instant paidAt, String account, String code) {
        return new PaymentNotification(
                "SEPAY", "txn-1", "bank-ref", account, code, amount, paidAt, "{}");
    }

    private PaymentResult confirm() {
        return service.confirmPayment(
                notification(booking.getTotalAmount(), now, "merchant", booking.getPaymentCode()));
    }

    private void noTickets() {
        verifyNoInteractions(tickets);
        verify(payments, never()).save(any());
    }

    @Test
    void successConvertsStockIssuesOnceAndEmailsOnlyAfterCommit() {
        // Kiểm tra: xác nhận đơn, chuyển tồn kho, cấp vé và gửi mail sau commit.
        PaymentResult result = confirm();
        assertTrue(result.newTicketsIssued());
        assertNull(result.refundId());
        assertEquals("CONFIRMED", receipt.getStatus());
        assertEquals(BookingStatusEnum.CONFIRMED, booking.getStatus());
        assertEquals("SEPAY", receipt.getPayment().getPaymentMethod());
        assertEquals(booking.getTotalAmount(), receipt.getPayment().getAmount());
        verify(reservations).convertHeldToSold(7L);
        verify(tickets).issueTickets(booking);
        var locks = inOrder(users, events, bookings);
        locks.verify(users).lockOwner(4L);
        locks.verify(events).lockEvent(1L);
        locks.verify(events).lockEvent(2L);
        locks.verify(bookings).findForPayment(booking.getPaymentCode());
        verifyNoInteractions(email);
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
        verify(email).sendPaymentConfirmationAsync(7L);
    }

    @Test
    void duplicateWebhookDoesNotLockChangeStockOrIssue() {
        // Kiểm tra: bỏ qua webhook trùng mà không khóa hay cấp thêm vé.
        when(receipts.register(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(null);
        assertFalse(confirm().newTicketsIssued());
        verifyNoInteractions(users, events, tickets, email, reservations, refunds);
        verify(receipts, never()).findById(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "104999", "105001"})
    void wrongAmountRetainsPendingAndRequiresReview(String amount) {
        // Kiểm tra: giữ đơn chờ và ghi nhận kiểm tra khi sai số tiền.
        service.confirmPayment(
                notification(new BigDecimal(amount), now, "merchant", booking.getPaymentCode()));
        assertEquals("AMOUNT_MISMATCH", receipt.getReviewReason());
        assertEquals("REVIEW_REQUIRED", receipt.getStatus());
        assertEquals(BookingStatusEnum.PENDING, booking.getStatus());
        verifyNoInteractions(reservations, refunds);
        noTickets();
    }

    @Test
    void wrongAccountIsRecordedWithoutLookingUpOrder() {
        // Kiểm tra: ghi nhận sai tài khoản nhận trước khi tìm đơn.
        service.confirmPayment(
                notification(booking.getTotalAmount(), now, "other", booking.getPaymentCode()));
        assertEquals("WRONG_ACCOUNT", receipt.getReviewReason());
        verify(bookings, never()).findIdByPaymentCode(any());
        noTickets();
    }

    @Test
    void unknownCodeIsRecordedForReview() {
        // Kiểm tra: ghi nhận mã thanh toán không tìm thấy đơn.
        when(bookings.findIdByPaymentCode(any())).thenReturn(Optional.empty());
        confirm();
        assertEquals("ORDER_NOT_FOUND", receipt.getReviewReason());
        noTickets();
    }

    @Test
    void missingCodeIsRecordedForReview() {
        // Kiểm tra: ghi nhận webhook thiếu mã thanh toán.
        service.confirmPayment(notification(booking.getTotalAmount(), now, "merchant", null));
        assertEquals("ORDER_NOT_FOUND", receipt.getReviewReason());
        noTickets();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "REFUNDED"})
    void secondPaymentRequiresRefundWithoutIssuingMoreTickets(String status) {
        // Kiểm tra: hoàn khoản thanh toán thêm mà không cấp vé trùng.
        booking.setStatus(BookingStatusEnum.valueOf(status));
        assertEquals(9L, confirm().refundId());
        assertEquals("DUPLICATE_PAYMENT", receipt.getReviewReason());
        noTickets();
    }

    @Test
    void cancelledOrderKeepsCancellationAndRefundsEvenWrongAmount() {
        // Kiểm tra: giữ trạng thái hủy và yêu cầu hoàn khoản nhận.
        booking.setStatus(BookingStatusEnum.CANCELLED);
        booking.setCancelReason("USER_CANCELLED");
        service.confirmPayment(
                notification(BigDecimal.TEN, now, "merchant", booking.getPaymentCode()));
        assertEquals("ORDER_CANCELLED", receipt.getReviewReason());
        assertEquals(BookingStatusEnum.CANCELLED, booking.getStatus());
        noTickets();
    }

    @Test
    void latePaymentReleasesPendingStockAndRequiresRefund() {
        // Kiểm tra: giải phóng vé và yêu cầu hoàn khi chuyển sau hạn.
        booking.setExpiresAt(now.minusSeconds(1));
        assertEquals(9L, confirm().refundId());
        verify(reservations).release(7L, "HOLD_EXPIRED", now);
        assertEquals("PAID_AFTER_EXPIRY", receipt.getReviewReason());
        noTickets();
    }

    @Test
    void exactDeadlineIsAccepted() {
        // Kiểm tra: chấp nhận khoản thanh toán đúng thời điểm hết hạn.
        booking.setExpiresAt(now);
        assertTrue(confirm().newTicketsIssued());
    }

    @ParameterizedTest
    @ValueSource(strings = {"EVENT_CANCELLED", "SHOW_CANCELLED", "SHOW_COMPLETED", "SHOW_ENDED"})
    void unavailableEventDoesNotIssue(String condition) {
        // Kiểm tra: không cấp vé khi sự kiện hoặc suất diễn không hợp lệ.
        Show show = booking.getDetails().getFirst().getTicketType().getShow();
        switch (condition) {
            case "EVENT_CANCELLED" -> show.getEvent().setStatus(EventStatusEnum.CANCELLED);
            case "SHOW_CANCELLED" -> show.setStatus(ShowStatusEnum.CANCELLED);
            case "SHOW_COMPLETED" -> show.setStatus(ShowStatusEnum.COMPLETED);
            default -> show.setEndTime(now);
        }
        confirm();
        assertEquals("EVENT_UNAVAILABLE", receipt.getReviewReason());
        verify(reservations).release(7L, "HOLD_EXPIRED", now);
        noTickets();
    }

    @Test
    void delayedWebhookRecoversStockForPaymentMadeOnTime() {
        // Kiểm tra: khôi phục tồn kho khi webhook muộn nhưng khách trả đúng hạn.
        booking.setStatus(BookingStatusEnum.CANCELLED);
        booking.setCancelReason("HOLD_EXPIRED");
        when(reservations.recoverExpiredReservation(7L)).thenReturn(true);
        assertTrue(confirm().newTicketsIssued());
        assertNull(booking.getCancelReason());
        verify(reservations, never()).convertHeldToSold(anyLong());
    }

    @Test
    void delayedWebhookWithoutStockRequiresRefund() {
        // Kiểm tra: yêu cầu hoàn khi không khôi phục được tồn kho.
        booking.setStatus(BookingStatusEnum.CANCELLED);
        booking.setCancelReason("HOLD_EXPIRED");
        confirm();
        assertEquals("NO_STOCK_AFTER_EXPIRY", receipt.getReviewReason());
        noTickets();
    }

    @Test
    void issuanceFailurePropagatesAndDoesNotScheduleEmail() {
        // Kiểm tra: truyền lỗi phát hành và không lên lịch gửi email.
        doThrow(new IllegalStateException("issue failed")).when(tickets).issueTickets(booking);
        assertThrows(IllegalStateException.class, this::confirm);
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verifyNoInteractions(email);

    }

    @Test
    void emailDispatchFailureIsRecordedWithoutUndoingConfirmation() {
        // Kiểm tra: lưu lỗi gửi email mà không hủy kết quả xác nhận.
        confirm();
        doThrow(new IllegalStateException("executor busy"))
                .when(email)
                .sendPaymentConfirmationAsync(7L);
        assertDoesNotThrow(
                () ->
                        TransactionSynchronizationManager.getSynchronizations()
                                .forEach(s -> s.afterCommit()));
        verify(bookings).saveEmailResult(7L, "FAILED", "EMAIL", "Chưa thể bắt đầu gửi email.");
        assertEquals(BookingStatusEnum.CONFIRMED, booking.getStatus());
    }

    @Test
    void freeOrderIssuesWithoutGatewayReceiptAndDefersEmail() {
        // Kiểm tra: cấp vé miễn phí và hoãn gửi email đến sau commit.
        booking.setTotalAmount(BigDecimal.ZERO);
        service.confirmFreeBooking(7L);
        verify(tickets).issueTickets(booking);
        verifyNoInteractions(email);
        verify(payments)
                .save(
                        argThat(
                                p ->
                                        "FREE".equals(p.getPaymentMethod())
                                                && p.getAmount().signum() == 0));
    }

    @Test
    void nonFreeOrConfirmedOrderIsNotIssuedByFreeFlow() {
        // Kiểm tra: không xử lý miễn phí cho đơn có tiền hoặc đã xác nhận.
        service.confirmFreeBooking(7L);
        booking.setTotalAmount(BigDecimal.ZERO);
        booking.setStatus(BookingStatusEnum.CONFIRMED);
        service.confirmFreeBooking(7L);
        noTickets();
    }
}
