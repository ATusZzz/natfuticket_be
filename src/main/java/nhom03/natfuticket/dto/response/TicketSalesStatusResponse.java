package nhom03.natfuticket.dto.response;

import java.time.Instant;
import java.util.List;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;

/** UC[25] Sales-status monitor grouped by show and ticket type. */
public record TicketSalesStatusResponse(
        Long eventId,
        String title,
        EventStatusEnum status,
        Instant startDate,
        List<ShowTicketSalesStatus> shows
) {
    public record ShowTicketSalesStatus(
            Long showId,
            String showName,
            Instant startTime,
            Instant endTime,
            ShowStatusEnum status,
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
