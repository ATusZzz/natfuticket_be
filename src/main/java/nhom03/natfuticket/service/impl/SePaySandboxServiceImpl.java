package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.SandboxTransferRequest;
import nhom03.natfuticket.dto.SandboxTransferResult;
import nhom03.natfuticket.dto.response.SandboxPaymentResponse;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.SandboxTransfer;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.SandboxTransferRepository;
import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.service.SandboxGateway;
import nhom03.natfuticket.service.SePaySandboxService;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SePaySandboxServiceImpl implements SePaySandboxService {
    private final BookingRepository bookings;
    private final SandboxTransferRepository transfers;
    private final SandboxGateway gateway;
    private final SePayConfig config;
    private final RefundRepository refunds;

    @Override
    public void completeRefundTransfer(long refundId) {
        var refund = refunds.findWithReceipt(refundId).orElseThrow();
        if (!"SUCCEEDED".equals(refund.getStatus())) return;
        var booking = refund.getPaymentReceipt().getBooking();
        long id = transfers.prepareTransfer(booking.getBookingId(), refundId,
                "REFUND-" + refundId, config.getBankAccountId(), config.getBuyerBankAccountId(),
                refund.getAmount());
        debitIfNeeded(id);
        creditIfNeeded(id);
    }

    @Override
    public SandboxPaymentResponse pay(long accountId, String code) {
        Booking b =
                bookings.findOwnedBooking(accountId, code)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy đơn."));
        if (b.getPaymentCode() == null) {
            String paymentCode =
                    config.getPaymentCodePrefix() + String.format("%012X", b.getBookingId());
            bookings.assignPaymentCode(b.getBookingId(), paymentCode);
            b.setPaymentCode(paymentCode);
        }
        if (b.getStatus() != BookingStatusEnum.PENDING || !b.getExpiresAt().isAfter(Instant.now()))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Đơn không còn nhận thanh toán.");
        if (b.getTotalAmount().signum() == 0)
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Đơn miễn phí không cần chuyển khoản.");
        if (b.getTotalAmount().compareTo(BigDecimal.valueOf(1000)) < 0)
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "SePay Sandbox chỉ mô phỏng từ 1.000đ.");
        long id =
                transfers.prepareTransfer(
                        b.getBookingId(),
                        null,
                        "PAY-" + b.getBookingCode(),
                        config.getBuyerBankAccountId(),
                        config.getBankAccountId(),
                        b.getTotalAmount());
        debitIfNeeded(id);
        creditIfNeeded(id);
        return new SandboxPaymentResponse(
                "WAITING_CONFIRMATION", "Đã chuyển khoản. Đang chờ xác nhận.");
    }

    private void debitIfNeeded(long id) {
        saveStepResult(id, true);
    }

    private void creditIfNeeded(long id) {
        saveStepResult(id, false);
    }

    private void saveStepResult(long id, boolean debit) {
        SandboxTransfer transfer = transfers.findTransfer(id);
        String state = debit ? transfer.getDebitStatus() : transfer.getCreditStatus();
        if ("SUCCESS".equals(state)) return;
        String marker = transfer.getOperationKey() + " " + (debit ? "OUT" : "IN");
        boolean refundCredit = transfer.getRefund() != null && !debit;
        String content = refundCredit
                ? "REFUND -" + transfer.getBooking().getBookingCode()
                : (transfer.getRefund() == null && !debit
                        ? transfer.getBooking().getPaymentCode() + " " : "") + marker;
        SandboxTransferRequest request =
                new SandboxTransferRequest(
                        debit
                                ? transfer.getSourceBankAccountId()
                                : transfer.getDestinationBankAccountId(),
                        debit ? "out" : "in",
                        transfer.getAmount(),
                        content);
        // Timeout không được gửi lại mù: tra cứu bằng nội dung riêng của bước.
        if ("UNKNOWN".equals(state)) {
            // Multiple refunds for the same booking can have identical displayed content.
            // Do not match an ambiguous credit to another refund or resend it blindly.
            if (refundCredit)
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Giao dịch hoàn tiền đang cần kiểm tra. Vui lòng liên hệ hỗ trợ.");
            String existing = gateway.findTransfer(request);
            if (existing != null) {
                transfers.saveStepResult(id, debit, "SUCCESS", existing, null);
                return;
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Giao dịch đang cần kiểm tra. Vui lòng liên hệ hỗ trợ.");
        }
        if (transfers.claimStep(id, debit) != 1)
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Yêu cầu thanh toán đang được xử lý.");
        try {
            SandboxTransferResult result =
                    debit
                            ? gateway.createOutgoingTransfer(request)
                            : gateway.createIncomingTransfer(request);
            transfers.saveStepResult(id, debit, "SUCCESS", result.transactionId(), null);
        } catch (Exception ex) {
            transfers.saveStepResult(
                    id,
                    debit,
                    "UNKNOWN",
                    null,
                    "Chưa xác định được kết quả; không tự động chuyển lại.");
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa xác định được kết quả chuyển khoản. Vui lòng kiểm tra trạng thái đơn.");
        }
    }
}
