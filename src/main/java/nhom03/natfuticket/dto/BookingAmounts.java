package nhom03.natfuticket.dto;

import java.math.BigDecimal;

public record BookingAmounts(BigDecimal subtotal, BigDecimal fee) {
    public BigDecimal total() {
        return subtotal.add(fee);
    }
}
