package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.*;
import nhom03.natfuticket.dto.request.PaymentHistoryRequest;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

class PaymentServiceTests {

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final BookingService bookingService = mock(BookingService.class);
    private final TransactionHistoryRepository history = mock(TransactionHistoryRepository.class);
    private final PaymentGatewaySelector selector = mock(PaymentGatewaySelector.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final PaymentConfirmationService confirmation = mock(PaymentConfirmationService.class);
    private final RefundService refunds = mock(RefundService.class);
    private final SePayConfig config = mock(SePayConfig.class);
    private final PaymentServiceImpl service =
            new PaymentServiceImpl(
                    bookings, bookingService, history, selector, confirmation, refunds, config);
    private Booking booking;

    @BeforeEach
    void setup() {
        booking = PaymentTestFixtures.booking();
        when(bookings.findOwnedBooking(4L, booking.getBookingCode()))
                .thenReturn(Optional.of(booking));
        when(selector.select("SEPAY")).thenReturn(gateway);
        when(config.getPaymentCodePrefix()).thenReturn("NATFU");
    }

    @Test
    void missingOrOtherOwnersOrderReturns404() {
        // Kiểm tra: trả 404 cho đơn không tồn tại hoặc không thuộc người mua.
        assertEquals(
                404,
                assertThrows(
                                ResponseStatusException.class,
                                () -> service.getPaymentInfo(99L, booking.getBookingCode()))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "CANCELLED", "REFUNDED", "EXPIRED"})
    void closedOrderCannotGetPaymentInformation(String state) {
        // Kiểm tra: không cấp thông tin thanh toán cho đơn đã đóng.
        if (state.equals("EXPIRED")) booking.setExpiresAt(Instant.now().minusSeconds(1));
        else booking.setStatus(BookingStatusEnum.valueOf(state));
        assertEquals(
                409,
                assertThrows(
                                ResponseStatusException.class,
                                () -> service.getPaymentInfo(4L, booking.getBookingCode()))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(gateway);
        verify(bookings, never()).assignPaymentCode(anyLong(), anyString());
    }

    @Test
    void assignsStablePaymentCodeOnlyWhenMissing() {
        // Kiểm tra: chỉ gán mã thanh toán ổn định khi chưa có mã.
        booking.setPaymentCode(null);
        service.getPaymentInfo(4L, booking.getBookingCode());
        service.getPaymentInfo(4L, booking.getBookingCode());
        verify(bookings, times(1)).assignPaymentCode(7L, "NATFU000000000007");
        verify(gateway, times(2)).getPaymentInfo(booking);
    }

    @Test
    void outgoingWebhookIsIgnored() {
        // Kiểm tra: bỏ qua webhook tiền ra.
        service.processNotification("body", "sig", "time");
        verifyNoInteractions(confirmation, refunds);
    }

    @Test
    void invalidSignaturePropagatesWithoutConfirmation() {
        // Kiểm tra: không xác nhận thanh toán khi chữ ký sai.
        when(gateway.verifyAndParseWebhook(any(), any(), any()))
                .thenThrow(
                        new ResponseStatusException(
                                org.springframework.http.HttpStatus.UNAUTHORIZED));
        assertThrows(
                ResponseStatusException.class,
                () -> service.processNotification("body", "sig", "time"));
        verifyNoInteractions(confirmation, refunds);
    }

    @Test
    void confirmedWebhookDoesNotStartRefund() {
        // Kiểm tra: không hoàn tiền khi webhook đã xác nhận thành công.
        var notification =
                new PaymentNotification(
                        "SEPAY",
                        "1",
                        "ref",
                        "merchant",
                        "code",
                        booking.getTotalAmount(),
                        Instant.now(),
                        "body");
        when(gateway.verifyAndParseWebhook("body", "sig", "time")).thenReturn(notification);
        when(confirmation.confirmPayment(notification))
                .thenReturn(new PaymentResult(3L, null, true));
        service.processNotification("body", "sig", "time");
        verify(confirmation).confirmPayment(notification);
        verifyNoInteractions(refunds);
    }

    @Test
    void requiredRefundIsExecutedOnceAndFailurePropagates() {
        // Kiểm tra: gọi hoàn tiền một lần và truyền lỗi xử lý ra ngoài.
        var notification =
                new PaymentNotification(
                        "SEPAY",
                        "1",
                        "ref",
                        "merchant",
                        "code",
                        booking.getTotalAmount(),
                        Instant.now(),
                        "body");
        when(gateway.verifyAndParseWebhook(any(), any(), any())).thenReturn(notification);
        when(confirmation.confirmPayment(notification))
                .thenReturn(new PaymentResult(3L, 9L, false));
        doThrow(new IllegalStateException("temporary failure")).when(refunds).executeRefund(9L);
        assertThrows(
                IllegalStateException.class,
                () -> service.processNotification("body", "sig", "time"));
        verify(refunds).executeRefund(9L);
    }

    @Test
    void historyUsesDefaultPageSizeAndOwner() {
        // Kiểm tra: lịch sử giao dịch dùng trang bốn mục và đúng chủ sở hữu.
        when(history.findHistoryRows(anyLong(), anyString(), anyInt(), anyLong()))
                .thenReturn(List.of());
        var page = service.getMyTransactions(4L, new PaymentHistoryRequest(null, null, null));
        assertEquals(4, page.size());
        assertFalse(page.hasMore());
        verify(history).findHistoryRows(4L, "", 4, 0L);
    }

    @Test
    void historyFilterUsesCorrectOffset() {
        // Kiểm tra: lọc trạng thái và tính offset lịch sử chính xác.
        when(history.countHistory(4L, "SUCCESS")).thenReturn(9L);
        when(history.findHistoryRows(anyLong(), anyString(), anyInt(), anyLong()))
                .thenReturn(List.of());
        var page = service.getMyTransactions(4L, new PaymentHistoryRequest("SUCCESS", 1, 4));
        assertTrue(page.hasMore());
        verify(history).findHistoryRows(4L, "SUCCESS", 4, 4L);
    }

    @Test
    void transactionDetailDoesNotExposeAnotherOwnersBooking() {
        // Kiểm tra: không đọc chi tiết giao dịch của người khác.
        when(history.findDetailRow(99L, "PAY-OTHER")).thenReturn(Optional.empty());
        assertThrows(
                ResponseStatusException.class, () -> service.getMyTransaction(99L, "PAY-OTHER"));
        verifyNoInteractions(bookingService);
    }

    @Test
    void transactionDetailMapsReferenceTimeAndLoadsOnlyOwnedBooking() {
        // Kiểm tra: ánh xạ mã đối chiếu, thời gian và đơn thuộc người mua.
        TransactionDetailRow row = mock(TransactionDetailRow.class);
        when(row.getTransactionCode()).thenReturn("PAY-1");
        when(row.getGatewayTransactionId()).thenReturn("SEPAY:txn-1");
        when(row.getBookingCode()).thenReturn("NATFU-TEST");
        when(row.getPaidAt()).thenReturn("2026-11-18T05:00:00Z");
        when(row.getEmailStatus()).thenReturn("SENT");
        when(history.findDetailRow(4L, "PAY-1")).thenReturn(Optional.of(row));
        when(history.findRefundRows(4L, "PAY-1")).thenReturn(List.of());
        var detail = service.getMyTransaction(4L, "PAY-1");
        assertEquals("SEPAY:txn-1", detail.transaction().gatewayTransactionId());
        assertEquals(Instant.parse("2026-11-18T05:00:00Z"), detail.transaction().paidAt());
        assertEquals("SENT", detail.emailStatus());
        verify(bookingService).get(4L, "NATFU-TEST");
    }
}
