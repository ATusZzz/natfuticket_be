package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AdminRevenueResponse(
        String from,
        String to,
        String timeZone,
        BigDecimal grossAmount,
        BigDecimal refundedBookingAmount,
        BigDecimal netSales,
        BigDecimal recordedPlatformFees,
        BigDecimal paidOutAmount,
        long successfulPayments,
        long ticketsSold,
        List<Daily> daily,
        List<Settlement> settlements) {
    public record Daily(
            String day,
            BigDecimal grossAmount,
            BigDecimal refundedBookingAmount,
            BigDecimal netSales) {}

    public record Settlement(
            Long id,
            String eventTitle,
            BigDecimal grossAmount,
            BigDecimal platformFee,
            BigDecimal netAmount,
            String status,
            Instant createdAt,
            Instant transferredAt) {}
}
