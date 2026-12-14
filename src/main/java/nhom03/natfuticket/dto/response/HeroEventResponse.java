package nhom03.natfuticket.dto.response;

import java.time.OffsetDateTime;

public record HeroEventResponse(long eventId, String title, String imageUrl, OffsetDateTime nextShow) {}
