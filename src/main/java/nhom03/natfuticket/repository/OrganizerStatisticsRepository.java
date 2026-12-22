package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Ticket;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;

public interface OrganizerStatisticsRepository extends Repository<Ticket, Long> {
    interface DailySales { String getDay(); Long getTicketsSold(); }
    interface TicketBreakdown { Long getShowId(); String getShowName(); Long getTicketTypeId(); String getTicketTypeName(); Long getSoldQuantity(); Long getCheckedInQuantity(); }
    interface Totals { Long getIssuedQuantity(); Long getSoldQuantity(); Long getCheckedInQuantity(); }
    interface CheckInTotals { Long getValidTickets(); Long getCheckedInTickets(); }

    @Query(value = """
            SELECT to_char(p.payment_time AT TIME ZONE 'Asia/Ho_Chi_Minh', 'YYYY-MM-DD') AS "day",
                   COALESCE(SUM(d.quantity), 0) AS "ticketsSold"
            FROM booking_details d JOIN bookings b ON b.booking_id = d.booking_id
            JOIN ticket_types tt ON tt.ticket_type_id = d.ticket_type_id
            JOIN shows s ON s.show_id = tt.show_id
            JOIN LATERAL (
                SELECT MIN(payment_time) AS payment_time
                FROM payments
                WHERE booking_id = b.booking_id AND status = 'SUCCESS'
            ) p ON p.payment_time >= :fromTime AND p.payment_time < :untilTime
            WHERE s.event_id = :eventId
            GROUP BY 1, date_trunc('day', p.payment_time AT TIME ZONE 'Asia/Ho_Chi_Minh')
            ORDER BY date_trunc('day', p.payment_time AT TIME ZONE 'Asia/Ho_Chi_Minh')
            """, nativeQuery = true)
    List<DailySales> findDailySales(@Param("eventId") Long eventId, @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @Query(value = """
            SELECT s.show_id AS "showId", s.show_name AS "showName", tt.ticket_type_id AS "ticketTypeId", tt.name AS "ticketTypeName",
                   tt.sold_quantity AS "soldQuantity", COALESCE(SUM(CASE WHEN t.is_checked_in THEN 1 ELSE 0 END), 0) AS "checkedInQuantity"
            FROM ticket_types tt JOIN shows s ON s.show_id = tt.show_id
            LEFT JOIN tickets t ON t.ticket_type_id = tt.ticket_type_id
            WHERE s.event_id = :eventId
            GROUP BY s.show_id, s.show_name, tt.ticket_type_id, tt.name, tt.sold_quantity
            ORDER BY s.start_time, tt.ticket_type_id
            """, nativeQuery = true)
    List<TicketBreakdown> findTicketBreakdown(@Param("eventId") Long eventId);

    @Query(value = """
            SELECT COALESCE(SUM(tt.total_quantity), 0) AS "issuedQuantity", COALESCE(SUM(tt.sold_quantity), 0) AS "soldQuantity",
                   COALESCE((SELECT COUNT(*) FROM tickets t JOIN shows s2 ON s2.show_id = t.show_id WHERE s2.event_id = :eventId AND t.is_checked_in = TRUE), 0) AS "checkedInQuantity"
            FROM ticket_types tt JOIN shows s ON s.show_id = tt.show_id WHERE s.event_id = :eventId
            """, nativeQuery = true)
    Totals findTotals(@Param("eventId") Long eventId);
    @Query(value="SELECT COALESCE(SUM(CASE WHEN t.status IN ('VALID','USED') THEN 1 ELSE 0 END),0) AS \"validTickets\", COALESCE(SUM(CASE WHEN t.status='USED' THEN 1 ELSE 0 END),0) AS \"checkedInTickets\" FROM tickets t JOIN shows s ON s.show_id=t.show_id WHERE s.event_id=:eventId",nativeQuery=true)
    CheckInTotals findCheckInTotals(@Param("eventId") Long eventId);

    @Query(value = """
            SELECT COUNT(t.ticket_id) FILTER (WHERE t.status IN ('VALID','USED')) AS "validTickets",
                   COUNT(t.ticket_id) FILTER (WHERE t.status = 'USED') AS "checkedInTickets"
            FROM shows s LEFT JOIN tickets t ON t.show_id = s.show_id
            WHERE s.event_id = :eventId AND s.show_id = :showId
            GROUP BY s.show_id
            """, nativeQuery = true)
    java.util.Optional<CheckInTotals> findShowCheckInTotals(@Param("eventId") Long eventId, @Param("showId") Long showId);
}
