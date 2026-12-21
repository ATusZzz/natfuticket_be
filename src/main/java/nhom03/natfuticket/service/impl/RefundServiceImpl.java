package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.dto.RefundCommand;
import nhom03.natfuticket.dto.RefundResult;
import nhom03.natfuticket.entity.PaymentReceipt;
import nhom03.natfuticket.entity.Refund;
import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.service.PaymentGateway;
import nhom03.natfuticket.service.RefundService;
import nhom03.natfuticket.service.RefundCompletionService;
import nhom03.natfuticket.service.SePaySandboxService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefundServiceImpl implements RefundService {
    private final RefundRepository refunds;
    private final PaymentGatewaySelector gateways;
    private final RefundCompletionService completion;
    private final SePaySandboxService sandbox;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Long requestRefund(PaymentReceipt receipt, String reason) {
        String key = "refund-receipt-" + receipt.getReceiptId();
        return refunds.findByBusinessKey(key)
                .map(Refund::getRefundId)
                .orElseGet(
                        () -> {
                            Refund r = new Refund();
                            r.setPaymentReceipt(receipt);
                            r.setBusinessKey(key);
                            // This key is sent to SePay, whose history survives database resets.
                            // Persist one globally unique key and reuse it for every retry.
                            r.setIdempotencyKey("refund-" + UUID.randomUUID());
                            r.setAmount(receipt.getAmount());
                            r.setReason(reason);
                            r.setStatus("WAITING");
                            r.setAttemptCount(0);
                            r.setCreatedAt(Instant.now());
                            return refunds.save(r).getRefundId();
                        });
    }

    @Override
    public void executeRefund(long id) {
        // Nhận quyền xử lý trong DB rồi gọi SePay bên ngoài khóa đơn.
        if (refunds.prepareAttempt(id) != 1) return;
        Refund r = refunds.findWithReceipt(id).orElseThrow();
        PaymentGateway gateway = gateways.select(r.getPaymentReceipt().getProvider());
        try {
            RefundResult result =
                    r.getGatewayRefundId() != null
                            ? gateway.getRefund(r.getGatewayRefundId())
                            : gateway.refund(
                                    new RefundCommand(
                                            gateway.findTransaction(
                                                    r.getPaymentReceipt().getBankReference()),
                                            r.getAmount(),
                                            r.getIdempotencyKey()));
            applyGatewayResult(id, result);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 429) {
                String status = r.getAttemptCount() != null && r.getAttemptCount() >= 3
                        ? "NEEDS_REVIEW"
                        : "WAITING";
                refunds.applyGatewayResult(
                        id,
                        status,
                        null,
                        "SePay đang giới hạn số request (HTTP 429). Hệ thống sẽ thử lại.");
                if ("NEEDS_REVIEW".equals(status)) {
                    log.warn("Hoàn tiền cần đối soát refundId={} reason=GATEWAY_RATE_LIMIT", id);
                }
                return;
            }
            boolean terminal =
                    ex.getStatusCode().is4xxClientError();
            refunds.applyGatewayResult(
                    id,
                    terminal ? "FAILED" : "NEEDS_REVIEW",
                    null,
                    "Cổng thanh toán chưa hoàn tất yêu cầu (HTTP "
                            + ex.getStatusCode().value()
                            + ").");
            log.warn("Cổng thanh toán từ chối hoàn tiền refundId={} status={} gatewayStatus={}",
                    id, terminal ? "FAILED" : "NEEDS_REVIEW", ex.getStatusCode().value());
        } catch (Exception ex) {
            refunds.applyGatewayResult(
                    id,
                    "NEEDS_REVIEW",
                    null,
                    "Chưa xác định được kết quả hoàn tiền. Cần kiểm tra giao dịch gốc.");
            log.error("Chưa xác định được kết quả hoàn tiền refundId={} errorType={}",
                    id, ex.getClass().getSimpleName());
        }
    }

    @Override
    public void checkRefund(long id) {
        Refund r = refunds.findWithReceipt(id).orElseThrow();
        if ("SUCCEEDED".equals(r.getStatus())) {
            completion.completeSuccessfulRefund(id);
            completeSandboxTransfer(id);
            return;
        }
        if (r.getGatewayRefundId() == null) return;
        applyGatewayResult(
                id,
                gateways.select(r.getPaymentReceipt().getProvider())
                        .getRefund(r.getGatewayRefundId()));
    }

    @Override
    public void retryRefund(long id) {
        executeRefund(id);
    }

    private void applyGatewayResult(long id, RefundResult result) {
        String status =
                switch (result.status()) {
                    case "succeeded" -> "SUCCEEDED";
                    case "failed", "rejected" -> "FAILED";
                    case "pending" -> "PENDING";
                    default -> "NEEDS_REVIEW";
                };
        int updated = refunds.applyGatewayResult(id, status, result.refundId(), null);
        if (updated == 1 && "SUCCEEDED".equals(status)) {
            log.info("Đã hoàn tiền refundId={}", id);
        } else if (updated == 1 && !"PENDING".equals(status)) {
            log.warn("Hoàn tiền cần kiểm tra refundId={} status={}", id, status);
        }
        if ("SUCCEEDED".equals(status)) {
            completion.completeSuccessfulRefund(id);
            completeSandboxTransfer(id);
        }
    }

    private void completeSandboxTransfer(long id) {
        try {
            sandbox.completeRefundTransfer(id);
        } catch (Exception ex) {
            log.error("Không thể hoàn tất chuyển tiền Sandbox refundId={} errorType={}",
                    id, ex.getClass().getSimpleName());
        }
    }
}
