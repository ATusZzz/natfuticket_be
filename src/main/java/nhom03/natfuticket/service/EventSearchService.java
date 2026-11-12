package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.EventSearchResponse;

public interface EventSearchService {
    EventSearchResponse search(EventSearchRequest request);
}
