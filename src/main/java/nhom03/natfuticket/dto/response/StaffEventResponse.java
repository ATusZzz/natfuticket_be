package nhom03.natfuticket.dto.response;

import java.time.Instant;
import java.util.List;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;

// Gate staff receive no sales, order, customer or account data.
public record StaffEventResponse(
        Long id, String title, String thumbnailUrl, Instant startDate, Instant endDate,
        EventStatusEnum status, List<Slot> shows) {
    public record Slot(Long showId, String showName, Instant startTime, Instant endTime,
                       String venueName, String city, ShowStatusEnum status) {}
}
