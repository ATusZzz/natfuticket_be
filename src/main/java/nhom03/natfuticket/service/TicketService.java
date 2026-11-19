package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.TicketSearchRequest;
import nhom03.natfuticket.dto.response.TicketDetailResponse;
import nhom03.natfuticket.dto.response.TicketPageResponse;
import nhom03.natfuticket.dto.response.TicketQrResponse;
import nhom03.natfuticket.entity.Booking;

public interface TicketService {
    void issueTickets(Booking booking);

    TicketPageResponse getMyTickets(long accountId, TicketSearchRequest request);

    TicketDetailResponse getMyTicket(long accountId, String code);

    TicketQrResponse getQr(long accountId, String code);
}
