package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.service.EventSearchService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventSearchService eventSearchService;

    @GetMapping
    public ResponseEntity<EventSearchResponse> search(@Valid EventSearchRequest request) {
        return ResponseEntity.ok(eventSearchService.search(request));
    }
}
