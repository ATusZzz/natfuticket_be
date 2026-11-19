package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface RefundSummaryRow {
    String getRefundCode();

    BigDecimal getAmount();

    String getReason();

    String getStatus();

    String getCompletedAt();
}
