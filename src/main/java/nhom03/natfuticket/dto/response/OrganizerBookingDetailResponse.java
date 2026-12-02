package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.time.Instant;

public record OrganizerBookingDetailResponse(String paymentMethod, List<Ticket> tickets, List<Refund> refunds) {
    public record Ticket(String ticketCode, String ticketTypeName, String status, Instant checkInTime) {}
    public record Refund(String refundCode, String status, BigDecimal amount, String reason, Instant completedAt) {}
}
