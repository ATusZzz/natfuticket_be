package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.EventDetailResponse;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.service.EventSearchService;
import nhom03.natfuticket.service.EventDetailService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventSearchService eventSearchService;
    private final EventDetailService eventDetailService;

    @GetMapping
    public ResponseEntity<EventSearchResponse> search(@Valid EventSearchRequest request) {
        return ResponseEntity.ok(eventSearchService.search(request));
    }

    @GetMapping("/{slug}")
    public ResponseEntity<EventDetailResponse> getDetail(@PathVariable("slug") String slug) {
        return ResponseEntity.ok(eventDetailService.getDetail(slug));
    }
}
