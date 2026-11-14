package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AdminEventDetailResponse(
        AdminEventResponse event, List<ShowInfo> shows, List<ReviewInfo> history) {
    public record ShowInfo(
            Long id,
            String name,
            Instant startsAt,
            Instant endsAt,
            String venue,
            String address,
            List<TicketInfo> ticketTypes) {}

    public record TicketInfo(
            Long id,
            String name,
            BigDecimal price,
            int totalQuantity,
            Instant saleStartsAt,
            Instant saleEndsAt) {}

    public record ReviewInfo(Long actorId, String decision, String reason, Instant createdAt) {}
}
