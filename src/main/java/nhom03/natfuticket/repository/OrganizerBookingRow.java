package nhom03.natfuticket.repository;
import java.math.BigDecimal;
import java.time.Instant;
public interface OrganizerBookingRow {
    Long getBookingId(); String getBookingCode(); String getContactName(); String getContactEmail(); String getContactPhone();
    Instant getBookingDate(); String getBookingStatus(); BigDecimal getTotalAmount(); Long getTicketQuantity(); String getTicketTypes();
}
