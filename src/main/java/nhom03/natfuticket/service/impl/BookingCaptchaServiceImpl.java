package nhom03.natfuticket.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.response.BookingCaptchaResponse;
import nhom03.natfuticket.dto.response.TurnstileVerificationResponse;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.service.BookingCaptchaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Slf4j
public class BookingCaptchaServiceImpl implements BookingCaptchaService {
    private static final Duration VALIDITY = Duration.ofMinutes(15);
    private static final String ACTION = "book_tickets";
    private static final String PREFIX = "natfu:booking-captcha:";
    private static final RedisScript<Long> BIND_REQUEST = RedisScript.of("""
            local saved = redis.call('GET', KEYS[1])
            if saved == ARGV[2] then return 1 end
            if saved ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[1], ARGV[2], 'KEEPTTL')
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ShowRepository shows;
    private final String secret;
    private final String hostname;
    private final RestClient turnstile;

    @Autowired
    public BookingCaptchaServiceImpl(StringRedisTemplate redis, ShowRepository shows,
            @Value("${app.turnstile.secret}") String secret,
            @Value("${app.turnstile.hostname}") String hostname) {
        this(redis, shows, secret, hostname, turnstileClient());
    }

    BookingCaptchaServiceImpl(StringRedisTemplate redis, ShowRepository shows, String secret,
            String hostname, RestClient turnstile) {
        this.redis = redis;
        this.shows = shows;
        this.secret = secret;
        this.hostname = hostname;
        this.turnstile = turnstile;
    }

    private static RestClient turnstileClient() {
        var timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(Duration.ofSeconds(3));
        timeouts.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(timeouts).build();
    }

    @Override
    public BookingCaptchaResponse verify(long accountId, long showId, String challenge) {
        if (secret.isBlank() || hostname.isBlank()) {
            log.error("Chưa cấu hình xác minh CAPTCHA reason=TURNSTILE_CONFIG_MISSING");
            throw unavailable();
        }
        long eventId = eventId(showId);
        var payload = new LinkedMultiValueMap<String, String>();
        payload.add("secret", secret);
        payload.add("response", challenge);
        try {
            var verified = turnstile.post()
                    .uri("https://challenges.cloudflare.com/turnstile/v0/siteverify")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(payload).retrieve().body(TurnstileVerificationResponse.class);
            if (verified == null || !verified.success() || !ACTION.equals(verified.action())
                    || !hostname.equalsIgnoreCase(verified.hostname())) {
                throw invalid("TURNSTILE_REJECTED");
            }
            var values = redis.opsForValue();
            String challengeId = challengeId(challenge);
            // Ngăn hai lượt xác minh đồng thời tạo hai mã cho cùng một token Turnstile.
            if (!Boolean.TRUE.equals(values.setIfAbsent(PREFIX + "used:" + challengeId, "1", Duration.ofMinutes(5)))) {
                throw invalid("TURNSTILE_REPLAYED");
            }
            String token = UUID.randomUUID().toString();
            values.set(PREFIX + "grant:" + token, scope(accountId, eventId), VALIDITY);
            return new BookingCaptchaResponse(token, VALIDITY.toSeconds());
        } catch (RestClientException ex) {
            log.error("Không thể xác minh CAPTCHA dependency=TURNSTILE errorType={}", ex.getClass().getSimpleName());
            throw unavailable();
        } catch (DataAccessException ex) {
            log.error("Không thể lưu xác nhận CAPTCHA dependency=REDIS errorType={}", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    @Override
    public void requireGrant(long accountId, long showId, String key, String token) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{16,100}")) {
            throw new ResponseStatusException(BAD_REQUEST, "Idempotency-Key không hợp lệ.");
        }
        if (token == null || !token.matches("[0-9a-f-]{36}")) throw invalid("GRANT_MISSING_OR_INVALID");
        String scope = scope(accountId, eventId(showId));
        try {
            if (!Long.valueOf(1).equals(redis.execute(BIND_REQUEST, List.of(PREFIX + "grant:" + token),
                    scope, scope + ":" + key))) {
                throw invalid("GRANT_REJECTED");
            }
        } catch (DataAccessException ex) {
            log.error("Không thể kiểm tra xác nhận CAPTCHA dependency=REDIS errorType={}", ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private long eventId(long showId) {
        return shows.findEventId(showId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Không tìm thấy suất diễn."));
    }

    private String challengeId(String challenge) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(challenge.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String scope(long accountId, long eventId) {
        return accountId + ":" + eventId;
    }

    private ResponseStatusException invalid(String reason) {
        log.debug("Từ chối xác minh CAPTCHA reason={}", reason);
        return new ResponseStatusException(UNPROCESSABLE_CONTENT, "Vui lòng xác minh CAPTCHA để đặt vé.");
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(SERVICE_UNAVAILABLE, "Hiện chưa thể xác minh CAPTCHA. Vui lòng thử lại.");
    }

}
