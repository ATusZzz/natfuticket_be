package nhom03.natfuticket.service.impl;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

import nhom03.natfuticket.entity.Ticket;
import nhom03.natfuticket.service.TicketQrService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.SecretKey;

@Service
public class TicketQrServiceImpl implements TicketQrService {
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public TicketQrServiceImpl(@Value("${TICKET_QR_SECRET}") String secret) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
    }

    @Override
    public String createReferenceHash() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public String createToken(Ticket t) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer("natfu-ticket")
                .audience()
                .add("ticket-check-in")
                .and()
                .subject(t.getTicketCode())
                .claim("purpose", "TICKET_QR")
                .claim("qr_token_hash", t.getQrTokenHash())
                .id(UUID.randomUUID().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(60)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    @Override
    public Claims verifyToken(String token) {
        Claims claims =
                Jwts.parser()
                        .verifyWith(key)
                        .requireIssuer("natfu-ticket")
                        .requireAudience("ticket-check-in")
                        .require("purpose", "TICKET_QR")
                        .build()
                        .parseSignedClaims(token)
                        .getPayload();
        if (claims.getExpiration() == null) throw new JwtException("QR thiếu thời gian hết hạn.");
        return claims;
    }
}
