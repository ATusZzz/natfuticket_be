package nhom03.natfuticket.repository;
import nhom03.natfuticket.entity.Booking;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
public interface OrganizerBookingRepository extends Repository<Booking, Long> {
    @Query(value = """
            SELECT b.booking_id AS "bookingId", b.booking_code AS "bookingCode", b.contact_name AS "contactName", b.contact_email AS "contactEmail", b.contact_phone AS "contactPhone", b.booking_date AS "bookingDate", b.status AS "bookingStatus", b.total_amount AS "totalAmount", COALESCE(SUM(d.quantity),0) AS "ticketQuantity", string_agg(DISTINCT tt.name, ', ') AS "ticketTypes"
            FROM bookings b JOIN booking_details d ON d.booking_id=b.booking_id JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id
            WHERE s.event_id=:eventId AND (:keyword='' OR LOWER(b.booking_code) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_name) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_email) LIKE LOWER(CONCAT('%',:keyword,'%')) OR b.contact_phone LIKE CONCAT('%',:keyword,'%'))
              AND (:status IS NULL OR b.status=CAST(:status AS varchar)) AND (:ticketTypeId IS NULL OR tt.ticket_type_id=:ticketTypeId)
            GROUP BY b.booking_id, b.booking_code, b.contact_name, b.contact_email, b.contact_phone, b.booking_date, b.status, b.total_amount
            ORDER BY b.booking_date DESC
            """, countQuery = """
            SELECT COUNT(DISTINCT b.booking_id) FROM bookings b JOIN booking_details d ON d.booking_id=b.booking_id JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id
            WHERE s.event_id=:eventId AND (:keyword='' OR LOWER(b.booking_code) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_name) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_email) LIKE LOWER(CONCAT('%',:keyword,'%')) OR b.contact_phone LIKE CONCAT('%',:keyword,'%'))
              AND (:status IS NULL OR b.status=CAST(:status AS varchar)) AND (:ticketTypeId IS NULL OR tt.ticket_type_id=:ticketTypeId)
            """, nativeQuery = true)
    Page<OrganizerBookingRow> search(@Param("eventId") Long eventId,@Param("keyword") String keyword,@Param("status") String status,@Param("ticketTypeId") Long ticketTypeId, Pageable pageable);
}
