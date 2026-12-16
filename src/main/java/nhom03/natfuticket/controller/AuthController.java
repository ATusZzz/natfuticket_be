package nhom03.natfuticket.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.dto.response.LoginResponse;
import nhom03.natfuticket.dto.response.MeResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.CookieService;
import org.springframework.http.CacheControl;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.OtpResponse;
import nhom03.natfuticket.service.AuthService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.DeferredCsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CookieService cookieService;
    private final JwtService jwtService;
    private final CsrfTokenRepository csrfTokenRepository;

    @PostMapping("/change-password")
    public ResponseEntity<MessageResponse> changePassword(
            Authentication authentication,
            @RequestBody ChangePasswordRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse response
    ) {
        MessageResponse result = authService.changePassword(
                ((CustomerUserDetails) authentication.getPrincipal()).getAccount().getAccountId(),
                request);
        cookieService.deleteTokenCookies(response);
        csrfTokenRepository.saveToken(null, servletRequest, response);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<OtpResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(authService.forgotPassword(request));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<MessageResponse> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(authService.resetPassword(request));
    }

    @GetMapping("/csrf")
    public ResponseEntity<?> csrf(
            @RequestAttribute("org.springframework.security.web.csrf.DeferredCsrfToken") DeferredCsrfToken csrfToken,
            @RequestParam(required = false) String format
    ) {
        String token = csrfToken.get().getToken();
        // FE gọi khác origin lấy token từ phản hồi; FE local vẫn đọc cookie như trước.
        if ("json".equals(format)) {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("token", token));
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/register")
    public ResponseEntity<OtpResponse> register(
            @Valid @RequestBody RegisterRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(authService.register(request));
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<MessageResponse> verifyOtp(
            @Valid @RequestBody VerifyOtpRequest request
    ) {
        return ResponseEntity.ok(authService.verifyOtp(request));
    }

    @PostMapping("/resend-otp")
    public ResponseEntity<OtpResponse> resendOtp(
            @Valid @RequestBody ResendOtpRequest request
    ) {
        return ResponseEntity.ok(authService.resendOtp(request));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse response
    ) {
        LoginResponse result = authService.login(request);
        if (result.otpResponse() != null) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .cacheControl(CacheControl.noStore())
                    .body(result.otpResponse());
        }

        cookieService.addTokenCookies(response, result.accessToken(), result.refreshToken());
        csrfTokenRepository.saveToken(null, servletRequest, response);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new MessageResponse("Đăng nhập thành công."));
    }

    @PostMapping("/refresh")
    public ResponseEntity<Void> refresh(HttpServletRequest request, HttpServletResponse response) {
        String refreshToken = jwtService.getTokenFromCookie(request, "refresh_token");
        cookieService.addAccessTokenCookie(response, authService.refreshAccessToken(refreshToken));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(authService.me(((CustomerUserDetails) authentication.getPrincipal())
                        .getAccount().getAccountId()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        authService.logout(jwtService.getTokenFromCookie(request, "refresh_token"));
        cookieService.deleteTokenCookies(response);
        csrfTokenRepository.saveToken(null, request, response);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
