package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record OrganizerEventResponse(
        Long id,
        String slug,
        String title,
        String thumbnailUrl,
        Instant startDate,
        Instant endDate,
        String status,
        String categoryName,
        String venueName,
        String city,
        long totalTickets,
        long soldTickets,
        BigDecimal revenue,
        int showCount,
        Instant createdAt,
        Instant updatedAt
) {}

