package nhom03.natfuticket.dto.response;

import java.time.Instant;
import java.util.List;

/** UC[24] Ticket inventory for one event, grouped by show and ticket type. */
public record TicketQuantityResponse(
        Long eventId,
        List<ShowTicketQuantity> shows
) {
    public record ShowTicketQuantity(
            Long showId,
            String showName,
            Instant startTime,
            String venueName,
            List<TicketTypeQuantity> ticketTypes
    ) {}

    public record TicketTypeQuantity(
            Long ticketTypeId,
            String ticketTypeName,
            long totalQuantity,
            long soldQuantity,
            long heldQuantity,
            long availableQuantity
    ) {}
}
