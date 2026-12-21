package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.enums.OtpPurposeEnum;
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
@Slf4j
public class OtpServiceImpl implements OtpService {

    private final StringRedisTemplate redisTemplate;

    private final SecureRandom random = new SecureRandom();

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-seconds:60}")
    private long resendSeconds;

    @Value("${app.password-reset.resend-seconds:300}")
    private long passwordResetResendSeconds;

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
        saveOtp(email, otp, OtpPurposeEnum.REGISTER);
    }

    @Override
    public void saveOtp(String email, String otp, OtpPurposeEnum purpose) {
        if (otp == null || !otp.matches("[0-9]{6}")) {
            throw new IllegalArgumentException(
                    "OTP phải gồm đúng 6 chữ số."
            );
        }

        String key = otpKey(email, purpose);
        long cooldownSeconds = purpose == OtpPurposeEnum.RESET_PASSWORD
                ? passwordResetResendSeconds : resendSeconds;

        // Chỉ cho phép gửi lại khi key cooldown đã hết hạn.
        Boolean allowed = redisTemplate.opsForValue().setIfAbsent(
                key + ":cooldown",
                "1",
                Duration.ofSeconds(cooldownSeconds)
        );

        if (!Boolean.TRUE.equals(allowed)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    purpose == OtpPurposeEnum.RESET_PASSWORD
                            ? "Bạn vừa yêu cầu mã OTP. Vui lòng chờ trước khi gửi lại."
                            : "Vui lòng chờ đủ %d giây kể từ lần gửi trước."
                                    .formatted(cooldownSeconds)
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
        return verifyOtp(email, otp, OtpPurposeEnum.REGISTER);
    }

    @Override
    public boolean verifyOtp(String email, String otp, OtpPurposeEnum purpose) {
        String key = otpKey(email, purpose);
        String attemptsKey = key + ":attempts";
        String savedAttempts = redisTemplate.opsForValue().get(attemptsKey);

        if (savedAttempts != null && Long.parseLong(savedAttempts) >= maxAttempts) {
            log.debug("Xác thực OTP bị từ chối purpose={} reason=OTP_ATTEMPTS_EXCEEDED", purpose);
            throw otpAttemptsExceeded();
        }

        String savedOtp = redisTemplate.opsForValue().get(key);

        if (savedOtp == null) {
            log.debug("Xác thực OTP bị từ chối purpose={} reason=OTP_EXPIRED_OR_MISSING", purpose);
            String message = purpose == OtpPurposeEnum.RESET_PASSWORD
                    ? "Mã OTP không còn hiệu lực. Vui lòng yêu cầu mã mới."
                    : "Mã OTP đã hết hạn. Vui lòng yêu cầu mã mới.";
            throw new IllegalArgumentException(message);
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
            log.warn("Xác thực OTP vượt giới hạn purpose={} reason=OTP_ATTEMPTS_EXCEEDED", purpose);
            throw otpAttemptsExceeded();
        }

        log.debug("Xác thực OTP bị từ chối purpose={} reason=OTP_INVALID", purpose);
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
        deleteOtp(email, OtpPurposeEnum.REGISTER);
    }

    @Override
    public void deleteOtp(String email, OtpPurposeEnum purpose) {
        String key = otpKey(email, purpose);

        redisTemplate.delete(List.of(
                key,
                key + ":attempts"
        ));

        // Giữ cooldown để vẫn phải chờ đủ thời gian gửi lại.
    }

    private String otpKey(String email, OtpPurposeEnum purpose) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                    "Email không được để trống."
            );
        }

        String prefix = switch (purpose) {
            case REGISTER -> "register:otp:";
            case RESET_PASSWORD -> "password-reset:otp:";
        };
        return prefix + email.strip().toLowerCase(Locale.ROOT);
    }
}
