package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminEventReviewRequest;
import nhom03.natfuticket.dto.request.AdminEventSearchRequest;
import nhom03.natfuticket.dto.response.AdminEventDetailResponse;
import nhom03.natfuticket.dto.response.AdminEventResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;

public interface AdminEventService {
    AdminPageResponse<AdminEventResponse> search(AdminEventSearchRequest request);

    AdminEventDetailResponse get(Long id);

    AdminEventResponse review(Long id, AdminEventReviewRequest request, Long actorId);
}
