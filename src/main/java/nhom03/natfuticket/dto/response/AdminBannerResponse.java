package nhom03.natfuticket.dto.response;

import java.time.Instant;

public record AdminBannerResponse(
        Long id,
        Long version,
        String title,
        String imageUrl,
        String targetUrl,
        boolean enabled,
        int sortOrder,
        Instant startsAt,
        Instant endsAt,
        Instant updatedAt) {}
