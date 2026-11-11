package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.response.EventDetailResponse;

public interface EventDetailService {
    EventDetailResponse getDetail(String slug);
}
