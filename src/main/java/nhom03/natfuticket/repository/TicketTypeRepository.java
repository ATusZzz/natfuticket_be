package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.TicketType;
import nhom03.natfuticket.enums.BookingStatusEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    @Query("""
            SELECT s.showId AS showId,
                   s.showName AS showName,
                   s.startTime AS showStartTime,
                   v.name AS venueName,
                   t.ticketTypeId AS ticketTypeId,
                   t.name AS ticketTypeName,
                   t.totalQuantity AS totalQuantity,
                   t.soldQuantity AS soldQuantity,
                   t.saleStartAt AS saleStartAt,
                   t.saleEndAt AS saleEndAt,
                   COALESCE(SUM(CASE WHEN b.status = :pendingStatus
                                      AND b.expiresAt > :now
                                     THEN d.quantity ELSE 0 END), 0) AS heldQuantity
            FROM TicketType t
            JOIN t.show s
            JOIN s.venue v
            LEFT JOIN t.bookingDetails d
            LEFT JOIN d.booking b
            WHERE s.event.eventId = :eventId
            GROUP BY s.showId, s.showName, s.startTime, v.name,
                     t.ticketTypeId, t.name, t.totalQuantity, t.soldQuantity, t.saleStartAt, t.saleEndAt
            ORDER BY s.startTime ASC, s.showId ASC, t.ticketTypeId ASC
            """)
    List<TicketTypeQuantityRow> findTicketQuantitiesByEventId(
            @Param("eventId") Long eventId,
            @Param("now") Instant now,
            @Param("pendingStatus") BookingStatusEnum pendingStatus
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM TicketType t
            WHERE t.show.showId IN (SELECT s.showId FROM Show s WHERE s.event.eventId = :eventId)
            """)
    void deleteAllByEventId(@Param("eventId") Long eventId);
}
