package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.RefundCommand;
import nhom03.natfuticket.dto.RefundResult;
import nhom03.natfuticket.dto.SandboxTransferRequest;
import nhom03.natfuticket.dto.SandboxTransferResult;
import nhom03.natfuticket.dto.request.SePayWebhookRequest;
import nhom03.natfuticket.dto.response.PaymentInfoResponse;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.service.PaymentGateway;
import nhom03.natfuticket.service.SandboxGateway;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
@RequiredArgsConstructor
public class SePayPaymentGateway implements PaymentGateway, SandboxGateway {
    private static final long MIN_API_REQUEST_INTERVAL_MS = 400L;

    private final RestClient sePayClient;
    private final SePayConfig config;
    private final ObjectMapper mapper;
    private long nextApiRequestAtMillis;

    @Override
    public String provider() {
        return "SEPAY";
    }

    @Override
    public PaymentInfoResponse getPaymentInfo(Booking b) {
        return new PaymentInfoResponse(
                b.getBookingCode(),
                b.getPaymentCode(),
                config.getBankName(),
                config.getAccountName(),
                config.getAccountNumber(),
                b.getTotalAmount(),
                b.getExpiresAt(),
                Instant.now());
    }

    @Override
    public PaymentNotification verifyAndParseWebhook(
            String raw, String signature, String timestamp) {
        try {
            // Chấp nhận cửa sổ gửi lại 33 phút; giao dịch vẫn được chống trùng trong DB.
            long signedAt = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - signedAt) > 2100)
                throw new IllegalArgumentException();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(
                    new SecretKeySpec(
                            config.getWebhookSecret().getBytes(StandardCharsets.UTF_8),
                            "HmacSHA256"));
            String expected =
                    "sha256="
                            + HexFormat.of()
                                    .formatHex(
                                            mac.doFinal(
                                                    (timestamp + "." + raw)
                                                            .getBytes(StandardCharsets.UTF_8)));
            if (signature == null
                    || !MessageDigest.isEqual(
                            expected.getBytes(StandardCharsets.UTF_8),
                            signature.getBytes(StandardCharsets.UTF_8)))
                throw new IllegalArgumentException();
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Chữ ký webhook không hợp lệ.");
        }
        try {
            SePayWebhookRequest r = mapper.readValue(raw, SePayWebhookRequest.class);
            if (!"in".equals(r.transferType())) return null;
            if (r.id() == null
                    || r.id().isBlank()
                    || r.accountNumber() == null
                    || r.transferAmount() == null
                    || r.transferAmount().signum() <= 0
                    || r.transferAmount().stripTrailingZeros().scale() > 0)
                throw new IllegalArgumentException();
            Instant paidAt =
                    LocalDateTime.parse(
                                    r.transactionDate(),
                                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                            .atZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                            .toInstant();
            if (paidAt.isAfter(Instant.now().plusSeconds(60))) throw new IllegalArgumentException();
            return new PaymentNotification(
                    provider(),
                    r.id(),
                    r.referenceCode(),
                    r.accountNumber(),
                    r.code(),
                    r.transferAmount(),
                    paidAt,
                    raw);
        } catch (Exception ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Dữ liệu webhook không hợp lệ.");
        }
    }

    @Override
    public RefundResult refund(RefundCommand c) {
        awaitApiSlot();
        JsonNode r =
                sePayClient
                        .post()
                        .uri("/transactions/{id}/refund", c.transactionId())
                        .header("X-Idempotency-Key", c.idempotencyKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("refund_amount", c.amount().longValueExact()))
                        .retrieve()
                        .body(JsonNode.class);
        return new RefundResult(
                r.path("data").path("refund_id").asText(), r.path("data").path("status").asText());
    }

    @Override
    public RefundResult getRefund(String id) {
        awaitApiSlot();
        JsonNode r =
                sePayClient
                        .get()
                        .uri("/bank-accounts/{bank}/refunds/{id}", config.getBankAccountId(), id)
                        .retrieve()
                        .body(JsonNode.class);
        return new RefundResult(
                r.path("data").path("refund_id").asText(), r.path("data").path("status").asText());
    }

    @Override
    public String findTransaction(String reference) {
        if (reference == null || reference.isBlank())
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Cần kiểm tra mã giao dịch ngân hàng.");
        awaitApiSlot();
        JsonNode r =
                sePayClient
                        .get()
                        .uri(
                                "/transactions?bank_account_id={bank}&reference_number={ref}&per_page=20",
                                config.getBankAccountId(),
                                reference)
                        .retrieve()
                        .body(JsonNode.class);
        String found = null;
        for (JsonNode t : r.path("data")) {
            if (reference.equals(t.path("reference_number").asText())
                    && t.path("amount_in").decimalValue().signum() > 0) {
                if (found != null)
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT, "Có nhiều giao dịch cần kiểm tra.");
                found = t.path("id").asText();
            }
        }
        if (found == null)
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Chưa tra được giao dịch gốc để hoàn tiền.");
        return found;
    }

    @Override
    public SandboxTransferResult createIncomingTransfer(SandboxTransferRequest r) {
        return simulate(r, "payment_in");
    }

    @Override
    public SandboxTransferResult createOutgoingTransfer(SandboxTransferRequest r) {
        return simulate(r, "payment_out");
    }

    private SandboxTransferResult simulate(SandboxTransferRequest r, String type) {
        awaitApiSlot();
        JsonNode result =
                sePayClient
                        .post()
                        .uri("/transactions/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(
                                Map.of(
                                        "type",
                                        type,
                                        "amount",
                                        r.amount().longValueExact(),
                                        "bank_account_xid",
                                        r.bankAccountId(),
                                        "overrides",
                                        Map.of("content", r.content())))
                        .retrieve()
                        .body(JsonNode.class);
        String xid = result.path("data").path("xid").asText();
        if (xid.isBlank())
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Chưa xác định được kết quả chuyển khoản.");
        return new SandboxTransferResult(xid);
    }

    @Override
    public String findTransfer(SandboxTransferRequest request) {
        awaitApiSlot();
        JsonNode result =
                sePayClient
                        .get()
                        .uri(
                                "/transactions?bank_account_id={id}&search={q}&per_page=100",
                                request.bankAccountId(),
                                request.content())
                        .retrieve()
                        .body(JsonNode.class);
        String id = null;
        for (JsonNode t : result.path("data")) {
            BigDecimal amount =
                    t.path("in".equals(request.direction()) ? "amount_in" : "amount_out")
                            .decimalValue();
            if (request.content().equals(t.path("transaction_content").asText())
                    && amount.compareTo(request.amount()) == 0) {
                if (id != null)
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT, "Giao dịch mô phỏng cần được kiểm tra.");
                id = t.path("id").asText();
            }
        }
        return id;
    }

    private synchronized void awaitApiSlot() {
        long waitMillis = nextApiRequestAtMillis - System.currentTimeMillis();
        if (waitMillis > 0) {
            try {
                Thread.sleep(waitMillis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "Đã gián đoạn khi gọi SePay.");
            }
        }
        nextApiRequestAtMillis = System.currentTimeMillis() + MIN_API_REQUEST_INTERVAL_MS;
    }
}
