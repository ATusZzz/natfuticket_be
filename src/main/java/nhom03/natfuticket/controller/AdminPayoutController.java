package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminPayoutRequest.*;
import nhom03.natfuticket.dto.request.AdminPayoutSearchRequest;
import nhom03.natfuticket.dto.response.AdminPayoutResponse.*;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.AdminPayoutService;

import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/payouts")
@RequiredArgsConstructor
public class AdminPayoutController {
    private final AdminPayoutService service;

    @GetMapping
    public ResponseEntity<Overview> search(@Valid AdminPayoutSearchRequest request) {
        return ResponseEntity.ok(service.search(request));
    }

    @GetMapping("/events/{eventId}")
    public ResponseEntity<Detail> detail(
            @PathVariable Long eventId, @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.detail(eventId, actor.getAccount().getAccountId()));
    }

    @PostMapping
    public ResponseEntity<Detail> create(
            @Valid @RequestBody Create request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(service.create(request, actor.getAccount().getAccountId()));
    }

    @PostMapping("/{id}/{action:start|reject|reopen|reset}")
    public ResponseEntity<Detail> decide(
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody Decision request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(
                service.decide(id, action, request, actor.getAccount().getAccountId()));
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<Detail> confirm(
            @PathVariable Long id,
            @Valid @RequestBody Confirm request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(service.confirm(id, request, actor.getAccount().getAccountId()));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@Valid AdminPayoutSearchRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=doi-soat.csv")
                .body(service.export(request));
    }
}
