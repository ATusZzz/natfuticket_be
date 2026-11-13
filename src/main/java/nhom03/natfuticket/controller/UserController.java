package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.UpdateProfileRequest;
import nhom03.natfuticket.dto.response.UserProfileResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {
    private final UserService userService;

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getProfile(Authentication authentication) {
        Long accountId = ((CustomerUserDetails) authentication.getPrincipal()).getAccount().getAccountId();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(userService.getProfile(accountId));
    }

    @PatchMapping(value = "/me", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UserProfileResponse> updateProfile(
            Authentication authentication,
            @Valid @RequestPart("profile") UpdateProfileRequest request,
            @RequestPart(value = "avatar", required = false) MultipartFile avatar) {
        Long accountId = ((CustomerUserDetails) authentication.getPrincipal()).getAccount().getAccountId();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(userService.updateProfile(accountId, request, avatar));
    }
}
