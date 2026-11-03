package nhom03.natfuticket.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import nhom03.natfuticket.enums.RoleEnum;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    @Value("${app.jwt.secret.access}")
    private String accessSecret;

    @Value("${app.jwt.secret.refresh}")
    private String refreshSecret;

    @Value("${app.jwt.access-token-expiration-ms}")
    private long accessTokenExpirationMs;

    @Value("${app.jwt.refresh-token-expiration-ms}")
    private long refreshTokenExpirationMs;

    @PostConstruct
    public void validateConfiguration() {
        if (accessSecret.equals(refreshSecret)) {
            throw new IllegalStateException("Access secret và refresh secret phải khác nhau");
        }

        if (accessTokenExpirationMs < 1000
                || refreshTokenExpirationMs <= accessTokenExpirationMs) {
            throw new IllegalStateException("Thời hạn JWT không hợp lệ");
        }

        // JJWT kiểm tra độ dài khóa ngay khi ứng dụng khởi động.
        key(true);
        key(false);
    }

    private SecretKey key(boolean isAccessToken) {
        String secret = isAccessToken ? accessSecret : refreshSecret;
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private String buildToken(
            Long accountId, String email, RoleEnum role, long sessionVersion,
            long expirationMs, boolean isAccessToken
    ) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(email)
                .claim("uid", accountId)
                .claim("role", role.name())
                .claim("sessionVersion", sessionVersion)
                .claim("tokenType", isAccessToken ? "ACCESS" : "REFRESH")
                .issuedAt(now)
                .expiration(expiry)
                .signWith(key(isAccessToken), Jwts.SIG.HS256)
                .compact();
    }

    public String generateAccessToken(
            Long accountId, String email, RoleEnum role, long sessionVersion
    ) {
        return buildToken(
                accountId, email, role, sessionVersion,
                accessTokenExpirationMs, true
        );
    }

    public String generateRefreshToken(
            Long accountId, String email, RoleEnum role, long sessionVersion
    ) {
        return buildToken(
                accountId, email, role, sessionVersion,
                refreshTokenExpirationMs, false
        );
    }

    public Claims extractClaims(String token, boolean isAccessToken) {
        Claims claims = Jwts.parser()
                .verifyWith(key(isAccessToken))
                .sig().clear().add(Jwts.SIG.HS256).and()
                .require("tokenType", isAccessToken ? "ACCESS" : "REFRESH")
                .build()
                .parseSignedClaims(token)
                .getPayload();

        if (claims.getExpiration() == null) {
            throw new JwtException("Token không có thời gian hết hạn");
        }

        return claims;
    }

    public String getTokenFromCookie(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();

        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (cookieName.equals(cookie.getName())) {
                    return cookie.getValue();
                }
            }
        }

        return null;
    }
}
