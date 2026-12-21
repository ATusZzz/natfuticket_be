package nhom03.natfuticket.service.impl;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.service.BookingCaptchaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class BookingCaptchaServiceImplTests {
    private static final String HOSTNAME = "natfuticket.phucng.dev";
    private static final String KEY = "booking-request-123";
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ShowRepository shows = mock(ShowRepository.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private MockRestServiceServer cloudflare;
    private BookingCaptchaService captcha;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        cloudflare = MockRestServiceServer.bindTo(builder).build();
        captcha = new BookingCaptchaServiceImpl(redis, shows, "fixture-secret", HOSTNAME, builder.build());
        when(shows.findEventId(30L)).thenReturn(Optional.of(7L));
    }

    @Test
    void issuesScopedGrantForFifteenMinutes() {
        respond(true, HOSTNAME, "book_tickets");
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(startsWith("natfu:booking-captcha:used:"), eq("1"), eq(Duration.ofMinutes(5))))
                .thenReturn(true);

        var grant = captcha.verify(4, 30, "fixture-challenge");

        assertEquals(900, grant.expiresInSeconds());
        assertDoesNotThrow(() -> UUID.fromString(grant.token()));
        verify(values).set("natfu:booking-captcha:grant:" + grant.token(), "4:7", Duration.ofMinutes(15));
        cloudflare.verify();
    }

    @ParameterizedTest
    @CsvSource({"false,natfuticket.phucng.dev,book_tickets", "true,other.example,book_tickets",
            "true,natfuticket.phucng.dev,other"})
    void rejectsInvalidTurnstileResponses(boolean success, String host, String action) {
        respond(success, host, action);

        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> captcha.verify(4, 30, "fixture-challenge")).getStatusCode().value());
        verifyNoInteractions(redis);
        cloudflare.verify();
    }

    @Test
    void refusesReplayWhenCloudflareAcceptsAnAlreadyRedeemedChallenge() {
        respond(true, HOSTNAME, "book_tickets");
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), eq("1"), eq(Duration.ofMinutes(5)))).thenReturn(false);

        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> captcha.verify(4, 30, "fixture-challenge")).getStatusCode().value());
        verify(values, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void requiresMatchingRedisGrantAndBindsItToTheRequestKey() {
        String token = UUID.randomUUID().toString();
        var redisKey = List.of("natfu:booking-captcha:grant:" + token);
        when(redis.execute(any(RedisScript.class), eq(redisKey), eq("4:7"), eq("4:7:" + KEY)))
                .thenReturn(1L);
        assertDoesNotThrow(() -> captcha.requireGrant(4, 30, KEY, token));

        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> captcha.requireGrant(5, 30, KEY, token)).getStatusCode().value());
        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> captcha.requireGrant(4, 30, KEY, null)).getStatusCode().value());
    }

    private void respond(boolean success, String host, String action) {
        cloudflare.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andExpect(content().string("secret=fixture-secret&response=fixture-challenge"))
                .andRespond(withSuccess(
                        """
                        {"success":%s,"hostname":"%s","action":"%s"}
                        """.formatted(success, host, action), MediaType.APPLICATION_JSON));
    }
}
