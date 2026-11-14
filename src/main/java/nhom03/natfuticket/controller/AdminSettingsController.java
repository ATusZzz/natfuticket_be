package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminSettingsRequest;
import nhom03.natfuticket.dto.response.AdminSettingsResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.SystemSettingsService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
public class AdminSettingsController {
    private final SystemSettingsService service;

    @GetMapping
    public ResponseEntity<AdminSettingsResponse> get() {
        return ResponseEntity.ok(service.get());
    }

    @PutMapping
    public ResponseEntity<AdminSettingsResponse> update(
            @Valid @RequestBody AdminSettingsRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(service.update(request, actor.getAccount().getAccountId()));
    }
}
