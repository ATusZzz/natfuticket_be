package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.TicketReservationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class TicketReservationServiceImpl implements TicketReservationService {
    private final TicketTypeRepository ticketTypes;
    private final BookingDetailRepository details;
    private final BookingRepository bookings;

    @Override
    public BookingStockRow lockStock(long ticketTypeId) {
        return ticketTypes.findStockRow(ticketTypeId).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND, "Không tìm thấy loại vé."));
    }

    @Override
    public void reserve(long bookingId, BookingStockRow stock, int quantity) {
        ticketTypes.changeReserved(stock.getId(), quantity);
        details.insertLine(bookingId, stock.getId(), quantity, stock.getPrice(),
                stock.getPrice().multiply(BigDecimal.valueOf(quantity)));
    }

    @Override
    public void release(long bookingId, String reason, Instant time) {
        for (var line : details.findLines(bookingId)) {
            lockStock(line.getTicketTypeId());
            ticketTypes.changeReserved(line.getTicketTypeId(), -line.getQuantity());
        }
        bookings.cancelOrder(bookingId, reason, time);
    }
}
