package nhom03.natfuticket.service.impl;

import jakarta.servlet.http.HttpServletResponse;
import nhom03.natfuticket.service.CookieService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
public class CookieServiceImpl implements CookieService {

    @Value("${app.jwt.access-token-expiration-ms}")
    private long accessTokenExpirationMs;

    @Value("${app.jwt.refresh-token-expiration-ms}")
    private long refreshTokenExpirationMs;

    @Value("${app.jwt.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${app.jwt.cookie.same-site:Lax}")
    private String cookieSameSite;

    @Override
    public void addTokenCookies(HttpServletResponse response, String accessToken, String refreshToken) {
        addAccessTokenCookie(response, accessToken);
        addCookie(response, "refresh_token", refreshToken, "/api/auth", Duration.ofMillis(refreshTokenExpirationMs));
    }

    @Override
    public void addAccessTokenCookie(HttpServletResponse response, String accessToken) {
        addCookie(response, "access_token", accessToken, "/", Duration.ofMillis(accessTokenExpirationMs));
    }

    @Override
    public void deleteTokenCookies(HttpServletResponse response) {
        addCookie(response, "access_token", "", "/", Duration.ZERO);
        addCookie(response, "refresh_token", "", "/api/auth", Duration.ZERO);
    }

    private void addCookie(HttpServletResponse response, String name, String value, String path, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path(path)
                .maxAge(maxAge)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }
}
