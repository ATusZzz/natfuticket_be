package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record EventDetailResponse(
        Long id,
        String slug,
        String title,
        ImageInfo description,
        String thumbnailUrl,
        Instant startDate,
        Instant endDate,
        EventStatusEnum status,
        CategoryInfo category,
        OrganizerInfo organizer,
        List<ImageInfo> images,
        List<ShowInfo> shows
) {
    public record CategoryInfo(Integer id, String slug, String name) {
    }

    public record OrganizerInfo(Long id, String name, String avatarUrl) {
    }

    public record ImageInfo(Long id, String url, ImageTypeEnum type) {
    }

    public record ShowInfo(
            Long id,
            String name,
            Instant startTime,
            Instant endTime,
            ShowStatusEnum status,
            VenueInfo venue,
            List<TicketTypeInfo> ticketTypes
    ) {
    }

    public record VenueInfo(
            Long id,
            String name,
            String address,
            String city,
            Double latitude,
            Double longitude
    ) {
    }

    public record TicketTypeInfo(
            Long id,
            String name,
            String description,
            BigDecimal price,
            int remainingQuantity,
            int maxPerOrder,
            Instant saleStartAt,
            Instant saleEndAt,
            String colorCode,
            List<MapZoneInfo> zones
    ) {
    }

    public record MapZoneInfo(Long id, Long mapImageId, JsonNode shape) {
    }
}
