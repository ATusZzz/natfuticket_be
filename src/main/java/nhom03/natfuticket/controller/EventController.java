package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.CancelEventResponse;
import nhom03.natfuticket.dto.response.CreateEventResponse;
import nhom03.natfuticket.dto.response.EventDetailResponse;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.EventDetailService;
import nhom03.natfuticket.service.EventSearchService;
import nhom03.natfuticket.service.EventService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventSearchService eventSearchService;
    private final EventDetailService eventDetailService;
    private final EventService eventService;

    @GetMapping
    public ResponseEntity<EventSearchResponse> search(@Valid EventSearchRequest request) {
        return ResponseEntity.ok(eventSearchService.search(request));
    }

    @GetMapping("/{slug}")
    public ResponseEntity<EventDetailResponse> getDetail(@PathVariable("slug") String slug) {
        return ResponseEntity.ok(eventDetailService.getDetail(slug));
    }

    /** Cập nhật bản nháp (DRAFT) của chính mình; có thể chuyển sang PENDING_REVIEW. */
    @PutMapping("/{eventId}")
    @PreAuthorize("hasAnyRole('CUSTOMER','ORGANIZER','ADMIN')")
    public ResponseEntity<CreateEventResponse> update(
            @PathVariable Long eventId,
            @Valid @RequestBody CreateEventRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.updateEvent(eventId, request, currentUserId(authentication)));
    }

    /** UC[34] Hủy sự kiện thuộc quyền quản lý của Organizer. */
    @PostMapping("/{eventId}/cancel")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<CancelEventResponse> cancel(
            @PathVariable Long eventId,
            @Valid @RequestBody CancelEventRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.cancelEvent(eventId, request, currentUserId(authentication)));
    }

    private static Long currentUserId(Authentication authentication) {
        User user = ((CustomerUserDetails) authentication.getPrincipal()).getAccount().getUser();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản chưa có hồ sơ người dùng.");
        }
        return user.getUserId();
    }

    /** UC[21] Tạo sự kiện (kèm UC[22] loại vé theo từng suất diễn). */
    @PostMapping
    @PreAuthorize("hasAnyRole('CUSTOMER','ORGANIZER','ADMIN')")
    public ResponseEntity<CreateEventResponse> create(
            @Valid @RequestBody CreateEventRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(eventService.createEvent(request, currentUserId(authentication)));
    }
}
