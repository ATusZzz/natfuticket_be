package nhom03.natfuticket.service;

import nhom03.natfuticket.service.impl.OtpServiceImpl;
import nhom03.natfuticket.enums.OtpPurposeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OtpServiceTests {

    private static final String EMAIL = "customer@natfu.test";
    private static final String KEY = "register:otp:" + EMAIL;

    private final Map<String, String> values = new HashMap<>();
    private final Map<String, Long> expiresAt = new HashMap<>();
    private long now;
    private OtpServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(operations);

        when(operations.get(anyString())).thenAnswer(call -> read(call.getArgument(0)));
        doAnswer(call -> {
            String key = call.getArgument(0);
            values.put(key, call.getArgument(1));
            expiresAt.put(key, now + ((Duration) call.getArgument(2)).toSeconds());
            return null;
        }).when(operations).set(anyString(), anyString(), any(Duration.class));

        when(operations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenAnswer(call -> {
                    String key = call.getArgument(0);
                    if (read(key) != null) {
                        return false;
                    }
                    values.put(key, call.getArgument(1));
                    expiresAt.put(key, now + ((Duration) call.getArgument(2)).toSeconds());
                    return true;
                });

        when(operations.increment(anyString())).thenAnswer(call -> {
            String key = call.getArgument(0);
            String current = read(key);
            long next = current == null ? 1 : Long.parseLong(current) + 1;
            values.put(key, String.valueOf(next));
            return next;
        });

        when(redis.expire(anyString(), any(Duration.class))).thenAnswer(call -> {
            String key = call.getArgument(0);
            if (read(key) == null) {
                return false;
            }
            expiresAt.put(key, now + ((Duration) call.getArgument(1)).toSeconds());
            return true;
        });

        when(redis.delete(anyString())).thenAnswer(call -> remove(call.getArgument(0)));
        when(redis.delete(anyCollection())).thenAnswer(call -> {
            Collection<String> keys = call.getArgument(0);
            return keys.stream().filter(this::remove).count();
        });

        service = new OtpServiceImpl(redis);
        ReflectionTestUtils.setField(service, "expirationSeconds", 300L);
        ReflectionTestUtils.setField(service, "resendSeconds", 60L);
        ReflectionTestUtils.setField(service, "passwordResetResendSeconds", 300L);
        ReflectionTestUtils.setField(service, "maxAttempts", 5);
    }

    @Test
    void resetOtpIsIsolatedFromRegistrationAndUses300SecondCooldown() {
        // Kiểm tra: tách OTP quên mật khẩu và OTP đăng ký, áp dụng thời gian chờ riêng.
        service.saveOtp(EMAIL, "111111");
        service.saveOtp(EMAIL, "222222", OtpPurposeEnum.RESET_PASSWORD);
        assertFalse(service.verifyOtp(EMAIL, "111111", OtpPurposeEnum.RESET_PASSWORD));
        assertTrue(service.verifyOtp(EMAIL, "222222", OtpPurposeEnum.RESET_PASSWORD));
        now = 60;
        service.saveOtp(EMAIL, "333333");
        assertThrows(ResponseStatusException.class,
                () -> service.saveOtp(EMAIL, "444444", OtpPurposeEnum.RESET_PASSWORD));
        now = 299;
        assertThrows(ResponseStatusException.class,
                () -> service.saveOtp(EMAIL, "444444", OtpPurposeEnum.RESET_PASSWORD));
        now = 300;
        service.saveOtp(EMAIL, "444444", OtpPurposeEnum.RESET_PASSWORD);
        service.deleteOtp(EMAIL, OtpPurposeEnum.RESET_PASSWORD);
        assertThrows(IllegalArgumentException.class,
                () -> service.verifyOtp(EMAIL, "444444", OtpPurposeEnum.RESET_PASSWORD));
        assertThrows(ResponseStatusException.class,
                () -> service.saveOtp(EMAIL, "555555", OtpPurposeEnum.RESET_PASSWORD));
    }

    @Test
    void generatedOtpAlwaysHasSixAsciiDigits() {
        // Kiểm tra: sinh OTP gồm sáu chữ số ASCII.
        for (int i = 0; i < 100; i++) {
            assertTrue(service.generateOtp().matches("[0-9]{6}"));
        }
    }

    @Test
    void normalizesEmailAndKeepsCorrectOtpUntilExplicitDeletion() {
        // Kiểm tra: chuẩn hóa email và giữ OTP đúng đến khi xóa.
        service.saveOtp("  CUSTOMER@NATFU.TEST  ", "012345");

        assertTrue(service.verifyOtp(EMAIL, "012345"));
        assertTrue(service.verifyOtp(EMAIL, "012345"));
        assertNull(read(KEY + ":attempts"));
        assertExpired(() -> service.verifyOtp("another@natfu.test", "012345"));
    }

    @Test
    void resendIsBlockedBefore60SecondsAndReplacesCodeAt60Seconds() {
        // Kiểm tra: chỉ cho gửi lại và thay OTP sau 60 giây.
        service.saveOtp(EMAIL, "012345");
        now = 59;

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> service.saveOtp(EMAIL, "654321"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, failure.getStatusCode());
        assertTrue(service.verifyOtp(EMAIL, "012345"));

        now = 60;
        service.saveOtp(EMAIL, "654321");

        assertFalse(service.verifyOtp(EMAIL, "012345"));
        assertTrue(service.verifyOtp(EMAIL, "654321"));
    }

    @Test
    void cooldownExpiryDoesNotAutomaticallyReplaceOtpAndOtpExpiresAtFiveMinutes() {
        // Kiểm tra: không tự thay OTP khi hết thời gian chờ và hết hạn sau năm phút.
        service.saveOtp(EMAIL, "012345");
        now = 60;
        assertTrue(service.verifyOtp(EMAIL, "012345"));
        now = 299;
        assertTrue(service.verifyOtp(EMAIL, "012345"));
        now = 300;
        assertExpired(() -> service.verifyOtp(EMAIL, "012345"));
    }

    @Test
    void fifthWrongAttemptInvalidatesCodeEvenIfNextAttemptIsCorrect() {
        // Kiểm tra: vô hiệu OTP sau lần nhập sai thứ năm.
        service.saveOtp(EMAIL, "012345");
        for (int i = 0; i < 4; i++) {
            assertFalse(service.verifyOtp(EMAIL, "999999"));
        }

        assertAttemptLimit(() -> service.verifyOtp(EMAIL, "999999"));
        assertAttemptLimit(() -> service.verifyOtp(EMAIL, "012345"));
        assertNull(read(KEY));
        assertEquals("5", read(KEY + ":attempts"));
        assertEquals("1", read(KEY + ":cooldown"));
    }

    @Test
    void savingNewCodeResetsLimitAndExpiredLimitDoesNotBlockForever() {
        // Kiểm tra: reset giới hạn khi tạo mã mới và khi bộ đếm hết hạn.
        service.saveOtp(EMAIL, "012345");
        for (int i = 0; i < 4; i++) {
            assertFalse(service.verifyOtp(EMAIL, "999999"));
        }
        assertAttemptLimit(() -> service.verifyOtp(EMAIL, "999999"));

        now = 60;
        service.saveOtp(EMAIL, "654321");
        assertNull(read(KEY + ":attempts"));
        assertTrue(service.verifyOtp(EMAIL, "654321"));

        for (int i = 0; i < 4; i++) {
            assertFalse(service.verifyOtp(EMAIL, "999999"));
        }
        assertAttemptLimit(() -> service.verifyOtp(EMAIL, "999999"));
        now = 360;
        assertExpired(() -> service.verifyOtp(EMAIL, "654321"));
        assertNull(read(KEY + ":attempts"));
    }

    @Test
    void laterWrongAttemptsDoNotExtendCounterOrOtpExpiration() {
        // Kiểm tra: không kéo dài hạn OTP hoặc bộ đếm khi tiếp tục nhập sai.
        service.saveOtp(EMAIL, "012345");
        now = 10;
        assertFalse(service.verifyOtp(EMAIL, "999999"));
        assertEquals(Long.valueOf(310), expiresAt.get(KEY + ":attempts"));

        now = 20;
        assertFalse(service.verifyOtp(EMAIL, "999999"));
        assertEquals(Long.valueOf(310), expiresAt.get(KEY + ":attempts"));
        assertEquals(Long.valueOf(300), expiresAt.get(KEY));
    }

    @Test
    void explicitDeletionKeepsCooldownAndNewCodeResetsWrongAttempts() {
        // Kiểm tra: xóa OTP nhưng giữ thời gian chờ gửi lại.
        service.saveOtp(EMAIL, "012345");
        for (int i = 0; i < 4; i++) {
            assertFalse(service.verifyOtp(EMAIL, "999999"));
        }

        now = 60;
        service.saveOtp(EMAIL, "654321");
        assertFalse(service.verifyOtp(EMAIL, "999999"));
        assertTrue(service.verifyOtp(EMAIL, "654321"));
        assertEquals("1", read(KEY + ":attempts"));

        service.deleteOtp(EMAIL);
        assertExpired(() -> service.verifyOtp(EMAIL, "654321"));
        assertNull(read(KEY + ":attempts"));
        assertThrows(ResponseStatusException.class,
                () -> service.saveOtp(EMAIL, "123456"));
    }

    @Test
    void rejectsBlankEmailAndInvalidOtpWithoutSavingAnything() {
        // Kiểm tra: từ chối email rỗng và mã OTP không hợp lệ.
        assertThrows(IllegalArgumentException.class, () -> service.saveOtp(null, "012345"));
        assertThrows(IllegalArgumentException.class, () -> service.saveOtp("  ", "012345"));
        assertThrows(IllegalArgumentException.class, () -> service.saveOtp(EMAIL, "12345"));
        assertThrows(IllegalArgumentException.class, () -> service.saveOtp(EMAIL, "abcdef"));
        assertThrows(IllegalArgumentException.class, () -> service.saveOtp(EMAIL, null));
        assertTrue(values.isEmpty());
        assertExpired(() -> service.verifyOtp(EMAIL, "012345"));
    }

    private void assertExpired(org.junit.jupiter.api.function.Executable action) {
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, action);
        assertEquals("Mã OTP đã hết hạn. Vui lòng yêu cầu mã mới.", failure.getMessage());
    }

    private void assertAttemptLimit(org.junit.jupiter.api.function.Executable action) {
        ResponseStatusException failure = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, failure.getStatusCode());
        assertEquals("Bạn đã nhập sai OTP 5 lần. Vui lòng yêu cầu mã mới.", failure.getReason());
    }

    private String read(String key) {
        Long deadline = expiresAt.get(key);
        if (deadline != null && deadline <= now) {
            remove(key);
        }
        return values.get(key);
    }

    private boolean remove(String key) {
        expiresAt.remove(key);
        return values.remove(key) != null;
    }
}
