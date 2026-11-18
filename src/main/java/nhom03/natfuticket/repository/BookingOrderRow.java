package nhom03.natfuticket.repository;


public interface BookingOrderRow {
    Long getId();
    Long getUserId();
    String getCode();
    String getStatus();
    String getExpiresAt();
    String getRequestHash();
}
