package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import java.util.List;
import nhom03.natfuticket.dto.request.HeroOrderRequest;
import nhom03.natfuticket.dto.request.HeroSelectionRequest;
import nhom03.natfuticket.dto.response.HeroEventResponse;
import nhom03.natfuticket.dto.response.HeroSelectionResponse;
import nhom03.natfuticket.service.HeroBannerService;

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

    private final HeroBannerService hero;

    @GetMapping("/events")
    public AdminPageResponse<HeroEventResponse> upcoming(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return hero.upcoming(q, page, size);
    }

    @GetMapping("/selection")
    public List<HeroSelectionResponse> selected() {
        return hero.selected();
    }

    @PostMapping("/selection")
    public ResponseEntity<Void> select(@Valid @RequestBody HeroSelectionRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        hero.select(request.eventId(), actor.getAccount().getAccountId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/selection/order")
    public ResponseEntity<Void> reorder(@Valid @RequestBody HeroOrderRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        hero.reorder(request, actor.getAccount().getAccountId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/selection/{bannerId}")
    public ResponseEntity<Void> remove(@PathVariable long bannerId,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        hero.remove(bannerId, actor.getAccount().getAccountId());
        return ResponseEntity.noContent().build();
    }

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
