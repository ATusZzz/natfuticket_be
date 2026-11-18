package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface BookingSettingsRow {
    Integer getHoldMinutes();
    Integer getMaxTickets();
    BigDecimal getFeePercent();
}
