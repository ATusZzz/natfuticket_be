package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record EventSearchResponse(
        List<Item> items,
        int page,
        int size,
        long total,
        boolean hasMore
) {
    public record Item(
            Long id,
            String slug,
            String title,
            String thumbnailUrl,
            String categorySlug,
            String categoryName,
            Instant startsAt,
            String venueName,
            String city,
            BigDecimal priceFrom
    ) {
    }
}
