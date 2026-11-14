package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record AdminTransactionDetailResponse(
        AdminTransactionResponse transaction, List<Item> items) {
    public record Item(
            String eventTitle,
            String ticketType,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal subtotal) {}
}
