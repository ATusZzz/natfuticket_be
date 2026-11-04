package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.service.OtpService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class OtpServiceImpl implements OtpService {

    private final StringRedisTemplate redisTemplate;

    private final SecureRandom random = new SecureRandom();

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-seconds:60}")
    private long resendSeconds;

    @Value("${app.otp.max-attempts:5}")
    private int maxAttempts;

    @Override
    public String generateOtp() {
        return String.format(
                Locale.ROOT,
                "%06d",
                random.nextInt(1_000_000)
        );
    }

    @Override
    public void saveOtp(String email, String otp) {
        if (otp == null || !otp.matches("[0-9]{6}")) {
            throw new IllegalArgumentException(
                    "OTP phải gồm đúng 6 chữ số."
            );
        }

        String key = otpKey(email);

        // Chỉ cho phép gửi lại khi key cooldown đã hết hạn.
        Boolean allowed = redisTemplate.opsForValue().setIfAbsent(
                key + ":cooldown",
                "1",
                Duration.ofSeconds(resendSeconds)
        );

        if (!Boolean.TRUE.equals(allowed)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ đủ %d giây kể từ lần gửi trước."
                            .formatted(resendSeconds)
            );
        }

        // OTP mới ghi đè OTP cũ và có thời hạn mới.
        redisTemplate.opsForValue().set(
                key,
                otp,
                Duration.ofSeconds(expirationSeconds)
        );

        // Bắt đầu lại số lần nhập sai cho OTP mới.
        redisTemplate.delete(key + ":attempts");
    }

    @Override
    public boolean verifyOtp(String email, String otp) {
        String key = otpKey(email);
        String attemptsKey = key + ":attempts";
        String savedAttempts = redisTemplate.opsForValue().get(attemptsKey);

        if (savedAttempts != null && Long.parseLong(savedAttempts) >= maxAttempts) {
            throw otpAttemptsExceeded();
        }

        String savedOtp = redisTemplate.opsForValue().get(key);

        if (savedOtp == null) {
            throw new IllegalArgumentException(
                    "Mã OTP đã hết hạn. Vui lòng yêu cầu mã mới."
            );
        }

        if (savedOtp.equals(otp)) {
            return true;
        }

        // Chỉ tăng bộ đếm khi nhập sai.
        Long attempts = redisTemplate.opsForValue()
                .increment(attemptsKey);

        if (Long.valueOf(1).equals(attempts)) {
            redisTemplate.expire(
                    attemptsKey,
                    Duration.ofSeconds(expirationSeconds)
            );
        }

        // Kiểm tra số lần thử = giới hạn -> xóa key
        if (attempts != null && attempts >= maxAttempts) {
            redisTemplate.delete(key);
            throw otpAttemptsExceeded();
        }

        return false;
    }

    private ResponseStatusException otpAttemptsExceeded() {
        return new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                "Bạn đã nhập sai OTP %d lần. Vui lòng yêu cầu mã mới."
                        .formatted(maxAttempts)
        );
    }

    @Override
    public void deleteOtp(String email) {
        String key = otpKey(email);

        redisTemplate.delete(List.of(
                key,
                key + ":attempts"
        ));

        // Giữ cooldown để vẫn phải chờ đủ thời gian gửi lại.
    }

    private String otpKey(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "Email không được để trống."
            );
        }

        return "register:otp:"
                + email.strip().toLowerCase(Locale.ROOT);
    }
}
