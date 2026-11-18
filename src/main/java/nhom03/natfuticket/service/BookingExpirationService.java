package nhom03.natfuticket.service;

public interface BookingExpirationService {
    void expire(long accountId, String code);
}
