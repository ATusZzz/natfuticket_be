package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminUserRoleRequest;
import nhom03.natfuticket.dto.request.AdminUserSearchRequest;
import nhom03.natfuticket.dto.request.AdminUserStatusRequest;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.AdminUserResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.AdminUserService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {
    private final AdminUserService service;

    @GetMapping
    public ResponseEntity<AdminPageResponse<AdminUserResponse>> search(
            @Valid AdminUserSearchRequest request) {
        return ResponseEntity.ok(service.search(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminUserResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(service.get(id));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<AdminUserResponse> changeStatus(
            @PathVariable Long id,
            @Valid @RequestBody AdminUserStatusRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(
                service.changeStatus(id, request, actor.getAccount().getAccountId()));
    }

    @PatchMapping("/{id}/role")
    public ResponseEntity<AdminUserResponse> changeRole(
            @PathVariable Long id,
            @Valid @RequestBody AdminUserRoleRequest request,
            @AuthenticationPrincipal CustomerUserDetails actor) {
        return ResponseEntity.ok(
                service.changeRole(id, request, actor.getAccount().getAccountId()));
    }
}
