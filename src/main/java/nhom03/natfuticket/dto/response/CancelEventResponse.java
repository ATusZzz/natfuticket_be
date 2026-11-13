package nhom03.natfuticket.dto.response;

public record CancelEventResponse(
        Long eventId,
        String status,
        int cancelledShowsCount,
        String reason,
        String message
) {}

