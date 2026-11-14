package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminBannerDeleteRequest;
import nhom03.natfuticket.dto.request.AdminBannerRequest;
import nhom03.natfuticket.dto.response.AdminBannerResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.BannerService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/banners")
@RequiredArgsConstructor
public class AdminBannerController {
    private final BannerService service;

    @GetMapping
    public ResponseEntity<AdminPageResponse<AdminBannerResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.list(page, size));
    }

    @PostMapping
    public ResponseEntity<AdminBannerResponse> create(
            @Valid @RequestBody AdminBannerRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.status(201)
                .body(service.create(request, actor.getAccount().getAccountId()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<AdminBannerResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody AdminBannerRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(service.update(id, request, actor.getAccount().getAccountId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable Long id,
            @Valid @RequestBody AdminBannerDeleteRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        service.delete(id, request.version(), request.reason(), actor.getAccount().getAccountId());
        return ResponseEntity.noContent().build();
    }
}
