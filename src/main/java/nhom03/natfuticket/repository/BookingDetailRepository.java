package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.BookingDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.math.BigDecimal;

public interface BookingDetailRepository extends JpaRepository<BookingDetail, Long> {
    @Modifying
    @Query(value = """
            INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal) VALUES (:bookingId,:ticketId,:quantity,:price,:amount)
            """, nativeQuery = true)
    int insertLine(@Param("bookingId") long bookingId, @Param("ticketId") long ticketId, @Param("quantity") int quantity, @Param("price") BigDecimal price, @Param("amount") BigDecimal amount);

    @Query(value = """
            SELECT ticket_type_id AS "ticketTypeId",quantity FROM booking_details WHERE booking_id=:id ORDER BY ticket_type_id
            """, nativeQuery = true)
    List<BookingLineRow> findLines(@Param("id") long id);

    @Query(value = """
            SELECT d.ticket_type_id AS "ticketTypeId",t.name,d.quantity,d.unit_price AS "unitPrice",d.subtotal
            FROM booking_details d JOIN ticket_types t USING(ticket_type_id) JOIN bookings b USING(booking_id)
            WHERE b.user_id=:userId AND b.booking_code=:code ORDER BY d.ticket_type_id
            """, nativeQuery = true)
    List<BookingItemRow> findItemRows(@Param("userId") long userId, @Param("code") String code);
}
