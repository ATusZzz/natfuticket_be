package nhom03.natfuticket.dto.response;

import java.time.Instant;

public record TicketSummaryResponse(
        String ticketCode,
        String status,
        String eventTitle,
        String thumbnailUrl,
        String showName,
        Instant startsAt,
        String venueName,
        String ticketType,
        String holderName) {}
