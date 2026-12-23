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
        List<Settlement> settlements,
        BigDecimal pendingPayout,
        Comparison comparison,
        List<PaymentMethod> paymentMethods,
        List<EventReconciliation> eventReconciliations,
        List<Period> weekly,
        List<Period> monthly,
        String source,
        BigDecimal estimatedPlatformFees) {
    public record Daily(
            String day,
            BigDecimal grossAmount,
            BigDecimal refundedBookingAmount,
            BigDecimal netSales,
            BigDecimal platformRevenue) {}

    public record Period(
            String from,
            String to,
            BigDecimal grossAmount,
            BigDecimal refundedBookingAmount,
            BigDecimal netSales,
            BigDecimal platformRevenue) {}

    public record Comparison(
            String previousFrom,
            String previousTo,
            BigDecimal netSalesChangePercent,
            BigDecimal platformRevenueChangePercent) {}

    public record PaymentMethod(String method, BigDecimal netSales, long transactionCount) {}

    public record EventReconciliation(
            Long eventId,
            String eventName,
            String organizerName,
            long ticketsSold,
            BigDecimal netGmv,
            BigDecimal platformRevenue,
            BigDecimal paidToOrganizer,
            BigDecimal pendingPayout,
            String status,
            long totalTickets,
            BigDecimal estimatedPlatformFee,
            boolean mixedSources) {}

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
