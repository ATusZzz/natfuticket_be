package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payment;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrganizerRevenueRepository extends Repository<Payment, Long> {

    /* EXISTS avoids counting a booking more than once if its payment history has multiple records. */
    @Query(value = """
            SELECT s.show_id AS "showId",
                   s.show_name AS "showName",
                   v.name AS "venueName",
                   tt.ticket_type_id AS "ticketTypeId",
                   tt.name AS "ticketTypeName",
                   COALESCE(SUM(CASE WHEN EXISTS (
                       SELECT 1 FROM payments p
                       WHERE p.booking_id = b.booking_id AND p.status = 'SUCCESS'
                   ) THEN d.subtotal ELSE 0 END), 0) AS "revenue"
            FROM ticket_types tt
            JOIN shows s ON s.show_id = tt.show_id
            JOIN venues v ON v.venue_id = s.venue_id
            LEFT JOIN booking_details d ON d.ticket_type_id = tt.ticket_type_id
            LEFT JOIN bookings b ON b.booking_id = d.booking_id
            WHERE s.event_id = :eventId
            GROUP BY s.show_id, s.show_name, v.name, tt.ticket_type_id, tt.name
            ORDER BY s.start_time ASC, s.show_id ASC, tt.ticket_type_id ASC
            """, nativeQuery = true)
    List<OrganizerRevenueRow> findRevenueByEventId(@Param("eventId") Long eventId);
}
