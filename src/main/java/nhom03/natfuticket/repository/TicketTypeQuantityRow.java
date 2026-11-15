package nhom03.natfuticket.repository;

import java.time.Instant;

/** Read-only projection used by the organizer ticket-quantity report. */
public interface TicketTypeQuantityRow {
    Long getShowId();
    String getShowName();
    Instant getShowStartTime();
    String getVenueName();
    Long getTicketTypeId();
    String getTicketTypeName();
    Integer getTotalQuantity();
    Integer getSoldQuantity();
    Long getHeldQuantity();
    Instant getSaleStartAt();
    Instant getSaleEndAt();
}
