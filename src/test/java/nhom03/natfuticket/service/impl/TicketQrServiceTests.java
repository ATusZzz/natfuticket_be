package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.*;

import javax.crypto.SecretKey;

class TicketQrServiceTests {
    private final byte[] bytes =
            "test-only-qr-signing-key-32-bytes!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private final SecretKey key = Keys.hmacShaKeyFor(bytes);
    private final TicketQrServiceImpl service =
            new TicketQrServiceImpl(Base64.getEncoder().encodeToString(bytes));

    @Test
    void createsDistinctRandomSha256References() {
        // Kiểm tra: sinh các mã tham chiếu SHA-256 khác nhau.
        Set<String> hashes = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String hash = service.createReferenceHash();
            assertTrue(hash.matches("[a-f0-9]{64}"));
            assertTrue(hashes.add(hash));
        }
    }

    @Test
    void tokenContainsTicketReferencePurposeAudienceAndSixtySecondLifetime() {
        // Kiểm tra: tạo QR đúng thông tin vé và thời hạn 60 giây.
        var ticket = PaymentTestFixtures.ticket();
        String token = service.createToken(ticket);
        Claims claims = service.verifyToken(token);
        assertEquals(ticket.getTicketCode(), claims.getSubject());
        assertEquals(ticket.getQrTokenHash(), claims.get("qr_token_hash"));
        assertEquals("TICKET_QR", claims.get("purpose"));
        assertEquals("natfu-ticket", claims.getIssuer());
        assertTrue(claims.getAudience().contains("ticket-check-in"));
        assertEquals(60000, claims.getExpiration().getTime() - claims.getIssuedAt().getTime());
        assertNotEquals(token, service.createToken(ticket));
    }

    private String signed(String issuer, String audience, String purpose, Instant expiry) {
        var b =
                Jwts.builder()
                        .issuer(issuer)
                        .audience()
                        .add(audience)
                        .and()
                        .subject("NFT-TEST")
                        .claim("purpose", purpose);
        if (expiry != null) b.expiration(Date.from(expiry));
        return b.signWith(key, Jwts.SIG.HS256).compact();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "issuer",
                "audience",
                "purpose",
                "expired",
                "missing-expiry",
                "other-key",
                "unsigned",
                "malformed",
                "tampered"
            })
    void rejectsInvalidTokensWithoutWaitingForRealTime(String kind) {
        // Kiểm tra: từ chối token sai chữ ký, bị sửa, hết hạn hoặc sai mục đích.
        String token =
                signed(
                        kind.equals("issuer") ? "other" : "natfu-ticket",
                        kind.equals("audience") ? "other" : "ticket-check-in",
                        kind.equals("purpose") ? "ACCESS" : "TICKET_QR",
                        kind.equals("missing-expiry")
                                ? null
                                : Instant.now().plusSeconds(kind.equals("expired") ? -60 : 60));
        if (kind.equals("other-key"))
            token =
                    new TicketQrServiceImpl(Base64.getEncoder().encodeToString(new byte[32]))
                            .createToken(PaymentTestFixtures.ticket());
        if (kind.equals("unsigned")) token = token.substring(0, token.lastIndexOf('.') + 1);
        if (kind.equals("malformed")) token = "not-a-jwt";
        if (kind.equals("tampered")) {
            String[] parts = token.split("\\.");
            String payload =
                    new String(
                                    Base64.getUrlDecoder().decode(parts[1]),
                                    java.nio.charset.StandardCharsets.UTF_8)
                            .replace("NFT-TEST", "NFT-STOLEN");
            token =
                    parts[0]
                            + "."
                            + Base64.getUrlEncoder()
                                    .withoutPadding()
                                    .encodeToString(
                                            payload.getBytes(
                                                    java.nio.charset.StandardCharsets.UTF_8))
                            + "."
                            + parts[2];
        }
        String invalid = token;
        assertThrows(JwtException.class, () -> service.verifyToken(invalid));
    }
}
