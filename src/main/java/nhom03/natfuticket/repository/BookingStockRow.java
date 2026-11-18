package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface BookingStockRow {
    Long getId();
    Long getShowId();
    String getName();
    BigDecimal getPrice();
    Integer getAvailable();
    Integer getMaxPerOrder();
    String getSaleStart();
    String getSaleEnd();
}
