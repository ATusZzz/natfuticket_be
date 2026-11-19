package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface TransactionHistoryRow {
    String getTransactionCode();

    String getGatewayTransactionId();

    String getBookingCode();

    String getEventTitle();

    String getMethod();

    BigDecimal getAmount();

    String getPaidAt();

    String getStatus();

    String getReason();
}
