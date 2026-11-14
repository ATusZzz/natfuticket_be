package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.EventStatusEnum;

import java.time.Instant;

public record AdminEventResponse(
        Long id,
        String title,
        String slug,
        EventStatusEnum status,
        String organizerName,
        String organizerEmail,
        String categoryName,
        String thumbnailUrl,
        String descriptionUrl,
        Instant startsAt,
        Instant endsAt,
        Instant updatedAt) {}
