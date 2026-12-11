package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.config.SePayConfig;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

class SePayWebhookTests {
    private final SePayConfig config = mock(SePayConfig.class);
    private final RestClient client = mock(RestClient.class);
    private final SePayPaymentGateway gateway =
            new SePayPaymentGateway(client, config, new ObjectMapper());
    private final String secret = "unit-test-only-webhook-secret";

    private String body(String direction, String amount, String id, String date) {
        return "{\"id\":\""
                + id
                + "\",\"transactionDate\":\""
                + date
                + "\",\"accountNumber\":\"merchant\",\"code\":\"NATFU000000000007\",\"transferType\":\""
                + direction
                + "\",\"transferAmount\":"
                + amount
                + ",\"referenceCode\":\"bank-ref\"}";
    }

    private String date() {
        return LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))
                .minusSeconds(2)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    private String sign(String raw, String timestamp) throws Exception {
        when(config.getWebhookSecret()).thenReturn(secret);
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256="
                + HexFormat.of()
                        .formatHex(
                                mac.doFinal(
                                        (timestamp + "." + raw).getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void verifiesRawBodyAndConvertsVietnamTimeWithoutCallingSePay() throws Exception {
        // Kiểm tra: xác minh raw body và chuyển thời gian Việt Nam mà không gọi SePay.
        String raw = body("in", "105000", "txn-1", date()),
                ts = Long.toString(Instant.now().getEpochSecond());
        var n = gateway.verifyAndParseWebhook(raw, sign(raw, ts), ts);
        assertEquals("SEPAY", n.provider());
        assertEquals("txn-1", n.providerTransactionId());
        assertEquals("bank-ref", n.bankReference());
        assertEquals("NATFU000000000007", n.paymentCode());
        assertEquals(raw, n.rawPayload());
        assertFalse(n.paidAt().isAfter(Instant.now()));
        verifyNoInteractions(client);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "missing-signature",
                "wrong-signature",
                "changed-body",
                "expired-timestamp",
                "future-timestamp",
                "invalid-timestamp"
            })
    void rejectsUntrustedWebhookBeforeBusinessLogic(String kind) throws Exception {
        // Kiểm tra: từ chối chữ ký, body hoặc timestamp không đáng tin.
        String raw = body("in", "100", "1", date()),
                ts = Long.toString(Instant.now().getEpochSecond());
        String sig = sign(raw, ts);
        switch (kind) {
            case "missing-signature" -> sig = null;
            case "wrong-signature" -> sig = "sha256=bad";
            case "changed-body" -> raw = raw.replace("100", "101");
            case "expired-timestamp" -> {
                ts = Long.toString(Instant.now().minusSeconds(2200).getEpochSecond());
                sig = sign(raw, ts);
            }
            case "future-timestamp" -> {
                ts = Long.toString(Instant.now().plusSeconds(2200).getEpochSecond());
                sig = sign(raw, ts);
            }
            default -> ts = "invalid";
        }
        String b = raw, s = sig, t = ts;
        assertEquals(
                401,
                assertThrows(
                                ResponseStatusException.class,
                                () -> gateway.verifyAndParseWebhook(b, s, t))
                        .getStatusCode()
                        .value());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "zero",
                "negative",
                "fraction",
                "missing-id",
                "invalid-date",
                "future-date",
                "malformed"
            })
    void signedButInvalidDataReturns400(String kind) throws Exception {
        // Kiểm tra: trả 400 cho dữ liệu sai dù chữ ký hợp lệ.
        String raw =
                body(
                        "in",
                        switch (kind) {
                            case "zero" -> "0";
                            case "negative" -> "-1";
                            case "fraction" -> "1.5";
                            default -> "100";
                        },
                        kind.equals("missing-id") ? "" : "1",
                        kind.equals("invalid-date")
                                ? "bad-date"
                                : kind.equals("future-date")
                                        ? LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))
                                                .plusMinutes(5)
                                                .format(
                                                        DateTimeFormatter.ofPattern(
                                                                "yyyy-MM-dd HH:mm:ss"))
                                        : date());
        if (kind.equals("malformed")) raw = "{";
        String b = raw, ts = Long.toString(Instant.now().getEpochSecond()), sig = sign(raw, ts);
        assertEquals(
                400,
                assertThrows(
                                ResponseStatusException.class,
                                () -> gateway.verifyAndParseWebhook(b, sig, ts))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(client);
    }

    @Test
    void signedOutgoingPaymentIsIgnored() throws Exception {
        // Kiểm tra: bỏ qua webhook tiền ra có chữ ký đúng.
        String raw = body("out", "100", "1", date()),
                ts = Long.toString(Instant.now().getEpochSecond());
        assertNull(gateway.verifyAndParseWebhook(raw, sign(raw, ts), ts));
        verifyNoInteractions(client);
    }
}
