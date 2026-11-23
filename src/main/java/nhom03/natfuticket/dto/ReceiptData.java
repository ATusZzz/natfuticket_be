package nhom03.natfuticket.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ReceiptData(
        Long bookingId,
        String bookingCode,
        String bankReference,
        String email,
        String contactName,
        String contactPhone,
        String eventTitle,
        String showName,
        Instant startsAt,
        String venueName,
        Instant paidAt,
        BigDecimal subtotal,
        BigDecimal fee,
        BigDecimal total,
        List<Item> items) {
    public record Item(String name, int quantity, BigDecimal price, BigDecimal subtotal) {}
}
