package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.response.BookingCaptchaResponse;

public interface BookingCaptchaService {
    BookingCaptchaResponse verify(long accountId, long showId, String challenge);

    void requireGrant(long accountId, long showId, String key, String token);
}
