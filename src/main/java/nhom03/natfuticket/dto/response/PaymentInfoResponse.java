package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentInfoResponse(
        String bookingCode,
        String paymentCode,
        String bankName,
        String accountName,
        String accountNumber,
        BigDecimal amount,
        Instant expiresAt,
        Instant serverTime) {}
