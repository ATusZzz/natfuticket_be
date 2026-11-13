package nhom03.natfuticket.dto.response;

public record CreateEventResponse(
        Long eventId,
        String slug,
        String status,
        String message
) {}
