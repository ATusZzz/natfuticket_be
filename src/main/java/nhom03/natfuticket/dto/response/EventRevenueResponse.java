package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.util.List;

/** UC[27] Event ticket revenue from successful payments only. */
public record EventRevenueResponse(
        Long eventId,
        BigDecimal totalRevenue,
        BigDecimal platformFeePercent,
        BigDecimal platformFee,
        BigDecimal netRevenue,
        List<ShowRevenue> shows
) {
    public record ShowRevenue(
            Long showId,
            String showName,
            String venueName,
            List<TicketTypeRevenue> ticketTypes
    ) {}

    public record TicketTypeRevenue(
            Long ticketTypeId,
            String ticketTypeName,
            BigDecimal revenue
    ) {}
}
