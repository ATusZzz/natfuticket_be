package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.EventPaymentInfoRequest;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse;

public interface OrganizerPaymentInfoService {

    OrganizerPaymentInfoResponse getPaymentInfo(Long eventId, Long organizerUserId);

    OrganizerPaymentInfoResponse upsertPaymentInfo(
            Long eventId, EventPaymentInfoRequest request, Long organizerUserId);
}
