package nhom03.natfuticket.repository;
import nhom03.natfuticket.entity.Booking;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import java.util.List;
public interface OrganizerBookingRepository extends Repository<Booking, Long> {
    interface TicketLine { Long getBookingId(); Long getTicketTypeId(); String getName(); Integer getQuantity(); String getShowName(); }
    interface IssuedTicket { String getTicketCode(); String getTicketTypeName(); String getStatus(); java.time.Instant getCheckInTime(); }
    interface RefundDetail { String getRefundCode(); String getStatus(); java.math.BigDecimal getAmount(); String getReason(); java.time.Instant getCompletedAt(); }
    @Query(value = """
            SELECT b.booking_id AS "bookingId", b.booking_code AS "bookingCode", b.contact_name AS "contactName", b.contact_email AS "contactEmail", b.contact_phone AS "contactPhone", b.booking_date AS "bookingDate", b.status AS "bookingStatus", b.total_amount AS "totalAmount", COALESCE(SUM(d.quantity),0) AS "ticketQuantity", string_agg(DISTINCT tt.name, ', ') AS "ticketTypes"
            FROM bookings b JOIN booking_details d ON d.booking_id=b.booking_id JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id
            WHERE s.event_id=:eventId AND (:keyword='' OR LOWER(b.booking_code) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_name) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_email) LIKE LOWER(CONCAT('%',:keyword,'%')) OR b.contact_phone LIKE CONCAT('%',:keyword,'%'))
              AND (:status IS NULL OR b.status=CAST(:status AS varchar)) AND (:ticketTypeId IS NULL OR EXISTS (SELECT 1 FROM booking_details fd WHERE fd.booking_id=b.booking_id AND fd.ticket_type_id=:ticketTypeId))
            GROUP BY b.booking_id, b.booking_code, b.contact_name, b.contact_email, b.contact_phone, b.booking_date, b.status, b.total_amount
            ORDER BY b.booking_date DESC
            """, countQuery = """
            SELECT COUNT(DISTINCT b.booking_id) FROM bookings b JOIN booking_details d ON d.booking_id=b.booking_id JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id
            WHERE s.event_id=:eventId AND (:keyword='' OR LOWER(b.booking_code) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_name) LIKE LOWER(CONCAT('%',:keyword,'%')) OR LOWER(b.contact_email) LIKE LOWER(CONCAT('%',:keyword,'%')) OR b.contact_phone LIKE CONCAT('%',:keyword,'%'))
              AND (:status IS NULL OR b.status=CAST(:status AS varchar)) AND (:ticketTypeId IS NULL OR EXISTS (SELECT 1 FROM booking_details fd WHERE fd.booking_id=b.booking_id AND fd.ticket_type_id=:ticketTypeId))
            """, nativeQuery = true)
    Page<OrganizerBookingRow> search(@Param("eventId") Long eventId,@Param("keyword") String keyword,@Param("status") String status,@Param("ticketTypeId") Long ticketTypeId, Pageable pageable);

    @Query(value="SELECT d.booking_id AS \"bookingId\", tt.ticket_type_id AS \"ticketTypeId\", tt.name AS name, d.quantity AS quantity, s.show_name AS \"showName\" FROM booking_details d JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id WHERE s.event_id=:eventId AND d.booking_id IN (:bookingIds) ORDER BY d.booking_id, tt.ticket_type_id", nativeQuery=true)
    List<TicketLine> findTicketLines(@Param("eventId") long eventId, @Param("bookingIds") List<Long> bookingIds);

    @Query(value="SELECT t.ticket_code AS \"ticketCode\", tt.name AS \"ticketTypeName\", t.status AS status, t.check_in_time AS \"checkInTime\" FROM tickets t JOIN booking_details d ON d.booking_detail_id=t.booking_detail_id JOIN ticket_types tt ON tt.ticket_type_id=t.ticket_type_id JOIN shows s ON s.show_id=t.show_id WHERE d.booking_id=:bookingId AND s.event_id=:eventId ORDER BY t.ticket_id", nativeQuery=true)
    List<IssuedTicket> findIssuedTickets(@Param("eventId") long eventId, @Param("bookingId") long bookingId);

    @Query(value="SELECT COALESCE(f.gateway_refund_id, 'REFUND-' || f.refund_id) AS \"refundCode\", f.status AS status, f.amount AS amount, f.reason AS reason, f.completed_at AS \"completedAt\" FROM refunds f JOIN payment_receipts r ON r.receipt_id=f.receipt_id WHERE r.booking_id=:bookingId ORDER BY f.refund_id", nativeQuery=true)
    List<RefundDetail> findRefunds(@Param("bookingId") long bookingId);

    @Query(value="SELECT p.payment_method FROM payments p WHERE p.booking_id=:bookingId AND p.status='SUCCESS' ORDER BY p.payment_time DESC NULLS LAST, p.payment_id DESC LIMIT 1", nativeQuery=true)
    java.util.Optional<String> findPaymentMethod(@Param("bookingId") long bookingId);

    @Query(value="SELECT EXISTS(SELECT 1 FROM booking_details d JOIN ticket_types tt ON tt.ticket_type_id=d.ticket_type_id JOIN shows s ON s.show_id=tt.show_id WHERE d.booking_id=:bookingId AND s.event_id=:eventId)", nativeQuery=true)
    boolean containsBooking(@Param("eventId") long eventId, @Param("bookingId") long bookingId);
}
