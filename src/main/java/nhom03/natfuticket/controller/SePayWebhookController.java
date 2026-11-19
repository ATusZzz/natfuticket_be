package nhom03.natfuticket.controller;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.service.PaymentService;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class SePayWebhookController {
    private final PaymentService payments;

    @PostMapping("/api/payments/sepay/webhook")
    public Map<String, Boolean> receive(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-SePay-Signature", required = false) String signature,
            @RequestHeader(value = "X-SePay-Timestamp", required = false) String timestamp) {
        payments.processNotification(rawBody, signature, timestamp);
        return Map.of("success", true);
    }
}
