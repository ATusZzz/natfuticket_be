package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AdminPayoutResponse(
        Long eventId,
        String eventName,
        String organizerName,
        Instant endedAt,
        Long payoutId,
        String payoutCode,
        String status,
        BigDecimal totalRevenue,
        BigDecimal platformFee,
        BigDecimal netAmount,
        String blockedReason,
        Instant transferredAt) {
    public record Overview(
            AdminPageResponse<AdminPayoutResponse> results,
            BigDecimal pending,
            BigDecimal processing,
            BigDecimal completed,
            long blocked) {}

    public record History(Long actorId, String action, String reason, Instant createdAt) {}

    public record Detail(
            AdminPayoutResponse item,
            long ticketsSold,
            BigDecimal refunded,
            String bankName,
            String accountHolderName,
            String accountNumber,
            String bankTransactionCode,
            Long revision,
            String preview,
            boolean canProcess,
            List<History> history) {}
}
