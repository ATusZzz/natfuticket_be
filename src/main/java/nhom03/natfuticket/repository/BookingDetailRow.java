package nhom03.natfuticket.repository;

import java.math.BigDecimal;

public interface BookingDetailRow {
    String getBookingCode();
    String getStatus();
    String getCancelReason();
    String getCancelledAt();
    String getBookingDate();
    String getExpiresAt();
    String getServerTime();
    String getEventTitle();
    String getEventSlug();
    String getThumbnailUrl();
    Long getShowId();
    String getShowName();
    String getStartsAt();
    String getVenueName();
    String getContactName();
    String getContactEmail();
    String getContactPhone();
    BigDecimal getSubtotal();
    BigDecimal getPlatformFeePercent();
    BigDecimal getPlatformFeeAmount();
    BigDecimal getTotalAmount();
}
