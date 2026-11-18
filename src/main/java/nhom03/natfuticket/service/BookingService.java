package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.CreateBookingRequest;
import nhom03.natfuticket.dto.response.BookingResponse;

public interface BookingService {
    BookingResponse create(long accountId, String key, CreateBookingRequest request);
    BookingResponse get(long accountId, String code);
    BookingResponse findByKey(long accountId, String key);
    BookingResponse cancel(long accountId, String code);
    BookingResponse.Page list(long accountId, String status, int page, int size);
}
