package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface BookingPaymentRow {
    String getReason();

    String getRefundStatus();

    BigDecimal getRefundAmount();

    String getTransactionCode();
    String getMethod();
    String getStatus();
    BigDecimal getAmount();
    String getPaidAt();
}
