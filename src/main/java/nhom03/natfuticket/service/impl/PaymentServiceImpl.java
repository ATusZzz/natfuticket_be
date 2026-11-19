package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.PaymentResult;
import nhom03.natfuticket.dto.request.PaymentHistoryRequest;
import nhom03.natfuticket.dto.response.PaymentDetailResponse;
import nhom03.natfuticket.dto.response.PaymentHistoryResponse;
import nhom03.natfuticket.dto.response.PaymentInfoResponse;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.TransactionDetailRow;
import nhom03.natfuticket.repository.TransactionHistoryRepository;
import nhom03.natfuticket.repository.TransactionHistoryRow;
import nhom03.natfuticket.service.BookingService;
import nhom03.natfuticket.service.PaymentConfirmationService;
import nhom03.natfuticket.service.PaymentGatewaySelector;
import nhom03.natfuticket.service.PaymentService;
import nhom03.natfuticket.service.RefundService;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {
    private final BookingRepository bookings;
    private final BookingService bookingService;
    private final TransactionHistoryRepository history;
    private final PaymentGatewaySelector gateways;
    private final PaymentConfirmationService confirmation;
    private final RefundService refunds;
    private final SePayConfig config;

    @Override
    public PaymentInfoResponse getPaymentInfo(long accountId, String code) {
        Booking b =
                bookings.findOwnedBooking(accountId, code)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy đơn."));
        if (b.getStatus() != BookingStatusEnum.PENDING || !b.getExpiresAt().isAfter(Instant.now()))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Đơn không còn nhận thanh toán.");
        if (b.getPaymentCode() == null) {
            String paymentCode =
                    config.getPaymentCodePrefix() + String.format("%012X", b.getBookingId());
            bookings.assignPaymentCode(b.getBookingId(), paymentCode);
            b.setPaymentCode(paymentCode);
        }
        return gateways.select("SEPAY").getPaymentInfo(b);
    }

    @Override
    public void processNotification(String raw, String signature, String timestamp) {
        PaymentNotification notification =
                gateways.select("SEPAY").verifyAndParseWebhook(raw, signature, timestamp);
        if (notification == null) return;
        PaymentResult result = confirmation.confirmPayment(notification);
        if (result.refundId() != null) {
            refunds.executeRefund(result.refundId());
        }
    }

    @Override
    public PaymentHistoryResponse getMyTransactions(long accountId, PaymentHistoryRequest r) {
        int page = r.page() == null ? 0 : r.page(), size = r.size() == null ? 4 : r.size();
        String status = r.status() == null ? "" : r.status();
        long total = history.countHistory(accountId, status);
        return new PaymentHistoryResponse(
                history.findHistoryRows(accountId, status, size, (long) page * size).stream()
                        .map(this::toItem)
                        .toList(),
                total,
                page,
                size,
                (long) (page + 1) * size < total);
    }

    @Override
    public PaymentDetailResponse getMyTransaction(long accountId, String code) {
        TransactionDetailRow row =
                history.findDetailRow(accountId, code)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch."));
        var refundRows =
                history.findRefundRows(accountId, code).stream()
                        .map(
                                r ->
                                        new PaymentDetailResponse.RefundInfo(
                                                r.getRefundCode(),
                                                r.getAmount(),
                                                r.getReason(),
                                                r.getStatus(),
                                                parse(r.getCompletedAt())))
                        .toList();
        return new PaymentDetailResponse(
                toItem(row),
                bookingService.get(accountId, row.getBookingCode()),
                refundRows,
                row.getEmailStatus());
    }

    private PaymentHistoryResponse.Item toItem(TransactionHistoryRow r) {
        return new PaymentHistoryResponse.Item(
                r.getTransactionCode(),
                r.getGatewayTransactionId(),
                r.getBookingCode(),
                r.getEventTitle(),
                r.getMethod(),
                r.getAmount(),
                parse(r.getPaidAt()),
                r.getStatus(),
                r.getReason());
    }

    private Instant parse(String s) {
        return s == null ? null : Instant.parse(s);
    }
}
