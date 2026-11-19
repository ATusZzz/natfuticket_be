package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentHistoryResponse(
        List<Item> items, long total, int page, int size, boolean hasMore) {
    public record Item(
            String transactionCode,
            String gatewayTransactionId,
            String bookingCode,
            String eventTitle,
            String method,
            BigDecimal amount,
            Instant paidAt,
            String status,
            String reason) {}
}
