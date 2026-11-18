package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface BookingItemRow {
    Long getTicketTypeId();
    String getName();
    Integer getQuantity();
    BigDecimal getUnitPrice();
    BigDecimal getSubtotal();
}
