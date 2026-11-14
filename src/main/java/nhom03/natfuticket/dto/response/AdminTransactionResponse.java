package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.enums.PaymentStatusEnum;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminTransactionResponse(
        Long id,
        String transactionCode,
        String gatewayTransactionId,
        String method,
        BigDecimal amount,
        PaymentStatusEnum status,
        Instant paymentTime,
        Long bookingId,
        String bookingCode,
        BookingStatusEnum bookingStatus,
        String customerName,
        String customerEmail) {}
