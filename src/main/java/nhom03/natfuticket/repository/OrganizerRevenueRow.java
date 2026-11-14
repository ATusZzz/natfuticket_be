package nhom03.natfuticket.repository;

import java.math.BigDecimal;

/** Read-only revenue row grouped by show and ticket type for UC[27]. */
public interface OrganizerRevenueRow {
    Long getShowId();
    String getShowName();
    String getVenueName();
    Long getTicketTypeId();
    String getTicketTypeName();
    BigDecimal getRevenue();
}
