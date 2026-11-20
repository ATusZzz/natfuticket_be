package nhom03.natfuticket.service;

import nhom03.natfuticket.repository.BookingStockRow;
import java.time.Instant;

public interface TicketReservationService {
    BookingStockRow lockStock(long ticketTypeId);
    void reserve(long bookingId, BookingStockRow stock, int quantity);
    void release(long bookingId, String reason, Instant time);

    void convertHeldToSold(long bookingId);

    boolean recoverExpiredReservation(long bookingId);
}
