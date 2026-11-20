package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PaymentDetailResponse(
        PaymentHistoryResponse.Item transaction,
        BookingResponse booking,
        List<RefundInfo> refunds,
        String emailStatus) {
    public record RefundInfo(
            String refundCode,
            BigDecimal amount,
            String reason,
            String status,
            Instant completedAt) {}
}
