package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminEventReviewRequest;
import nhom03.natfuticket.dto.request.AdminEventSearchRequest;
import nhom03.natfuticket.dto.response.AdminEventDetailResponse;
import nhom03.natfuticket.dto.response.AdminEventResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.AdminEventService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/events")
@RequiredArgsConstructor
public class AdminEventController {
    private final AdminEventService service;

    @GetMapping
    public ResponseEntity<AdminPageResponse<AdminEventResponse>> search(
            @Valid AdminEventSearchRequest request) {
        return ResponseEntity.ok(service.search(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminEventDetailResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(service.get(id));
    }

    @PatchMapping("/{id}/review")
    public ResponseEntity<AdminEventResponse> review(
            @PathVariable Long id,
            @Valid @RequestBody AdminEventReviewRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(service.review(id, request, actor.getAccount().getAccountId()));
    }
}
