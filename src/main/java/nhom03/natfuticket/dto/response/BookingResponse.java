package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BookingResponse(
        String bookingCode, String status, String cancelReason, Instant cancelledAt,
        Instant bookingDate, Instant expiresAt, Instant serverTime,
        String eventTitle, String eventSlug, String thumbnailUrl,
        Long showId, String showName, Instant startsAt, String venueName,
        String contactName, String contactEmail, String contactPhone,
        BigDecimal subtotal, BigDecimal platformFeePercent, BigDecimal platformFeeAmount,
        BigDecimal totalAmount, List<Item> items, List<PaymentInfo> payments
) {
    public record Item(Long ticketTypeId, String name, int quantity, BigDecimal unitPrice, BigDecimal subtotal) {}
    public record PaymentInfo(String transactionCode, String method, String status, BigDecimal amount, Instant paidAt,
            String reason,
            String refundStatus,
            BigDecimal refundAmount) {}
    public record Summary(String bookingCode, String status, String cancelReason, Instant bookingDate,
                          Instant expiresAt, Instant serverTime, String eventTitle, String eventSlug,
                          String thumbnailUrl, String showName, Instant startsAt, String venueName,
                          BigDecimal totalAmount) {}
    public record Page(List<Summary> items, long total, int page, int size, boolean hasMore) {}
}
