package nhom03.natfuticket.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentNotification(
        String provider,
        String providerTransactionId,
        String bankReference,
        String accountNumber,
        String paymentCode,
        BigDecimal amount,
        Instant paidAt,
        String rawPayload) {}
