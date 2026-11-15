package nhom03.natfuticket.dto.response;

import java.time.Instant;
import java.util.List;

/** UC[25] Sales-status monitor grouped by show and ticket type. */
public record TicketSalesStatusResponse(
        Long eventId,
        List<ShowTicketSalesStatus> shows
) {
    public record ShowTicketSalesStatus(
            Long showId,
            String showName,
            Instant startTime,
            String venueName,
            List<TicketTypeSalesStatus> ticketTypes
    ) {}

    public record TicketTypeSalesStatus(
            Long ticketTypeId,
            String ticketTypeName,
            Instant saleStartAt,
            Instant saleEndAt,
            long totalQuantity,
            long soldQuantity,
            long remainingQuantity,
            int soldPercentage,
            String status
    ) {}
}
