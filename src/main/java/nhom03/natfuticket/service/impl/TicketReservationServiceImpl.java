package nhom03.natfuticket.service.impl;

import lombok.Setter;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.logging.TransactionLog;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.TicketReservationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class TicketReservationServiceImpl implements TicketReservationService {
    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;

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
        if (stock.getAvailable() == quantity) homepageCache.inventoryChanged();
        details.insertLine(bookingId, stock.getId(), quantity, stock.getPrice(),
                stock.getPrice().multiply(BigDecimal.valueOf(quantity)));
    }

    @Override
    public void release(long bookingId, String reason, Instant time) {
        boolean availableAgain = false;
        for (var line : details.findLines(bookingId)) {
            var stock = lockStock(line.getTicketTypeId());
            if (stock.getAvailable() == 0) availableAgain = true;
            ticketTypes.changeReserved(line.getTicketTypeId(), -line.getQuantity());
        }
        if (availableAgain) homepageCache.inventoryChanged();
        if (bookings.cancelOrder(bookingId, reason, time) == 1) {
            TransactionLog.afterCommit(() -> log.info(
                    "Đã giải phóng vé giữ chỗ bookingId={} reason={}", bookingId, reason));
        }
    }

    @Override
    public void convertHeldToSold(long bookingId) {
        for (BookingLineRow line : details.findLines(bookingId)) {
            lockStock(line.getTicketTypeId());
            if (ticketTypes.sellReserved(line.getTicketTypeId(), line.getQuantity()) != 1)
                throw new IllegalStateException("Số lượng vé giữ không khớp.");
}
    }

    @Override
    public boolean recoverExpiredReservation(long bookingId) {
        // Khóa đủ các loại vé rồi mới quyết định bán lại, tránh cập nhật dở dang.
        List<BookingLineRow> lines = details.findLines(bookingId);
        boolean enough = true;
        boolean soldOut = false;
        for (BookingLineRow line : lines) {
            int available = lockStock(line.getTicketTypeId()).getAvailable();
            if (available < line.getQuantity()) enough = false;
            if (available == line.getQuantity()) soldOut = true;
        }
        if (!enough) return false;
        for (BookingLineRow line : lines)
            if (ticketTypes.sellAvailable(line.getTicketTypeId(), line.getQuantity()) != 1)
                throw new IllegalStateException("Không thể xác nhận tồn kho.");
        if (soldOut) homepageCache.inventoryChanged();
        return true;
    }
}
