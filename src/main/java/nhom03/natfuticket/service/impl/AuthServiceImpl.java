package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.OtpResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.AuthService;
import nhom03.natfuticket.service.EmailService;
import nhom03.natfuticket.service.OtpService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final EmailService emailService;

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-seconds:60}")
    private long resendSeconds;

    @Override
    @Transactional
    public OtpResponse register(RegisterRequest request) {
        String email = request.email()
                .strip()
                .toLowerCase(Locale.ROOT);

        if (accountRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email đã được đăng ký."
            );
        }

        if (!request.password().equals(request.confirmation())) {
            throw new IllegalArgumentException(
                    "Mật khẩu xác nhận không khớp."
            );
        }

        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Mật khẩu không được vượt quá 72 byte UTF-8."
            );
        }

        Account account = new Account();
        account.setEmail(email);
        account.setPasswordHash(
                passwordEncoder.encode(request.password())
        );
        account.setRole(RoleEnum.CUSTOMER);
        account.setIsActive(true);
        account.setIsEmailVerified(false);
        account.setSessionVersion(0L);

        try {
            accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            // Ràng buộc DB vẫn kiểm tra khi hai request đăng ký đồng thời.
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Thông tin tài khoản bị trùng hoặc không hợp lệ.",
                    ex
            );
        }

        User user = new User();
        user.setFullName(request.fullName());
        user.setPhone(request.phone());
        user.setAccount(account);

        userRepository.saveAndFlush(user);
        account.setUser(user);

        String otp = otpService.generateOtp();
        Instant issuedAt = Instant.now();

        otpService.saveOtp(email, otp);

        // Redis không tự rollback theo transaction JPA.
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int completionStatus) {
                        if (completionStatus == STATUS_ROLLED_BACK) {
                            deleteOtp(email);
                        }
                    }
                }
        );

        emailService.sendVerificationOtp(email, otp);

        return new OtpResponse(
                "Đăng ký thành công. Vui lòng kiểm tra email để xác thực.",
                email,
                issuedAt.plusSeconds(expirationSeconds),
                issuedAt.plusSeconds(resendSeconds)
        );
    }

    @Override
    @Transactional
    public MessageResponse verifyOtp(VerifyOtpRequest request) {
        String email = request.email();

        Account account = accountRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tài khoản không tồn tại."
                ));

        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị khóa."
            );
        }

        if (!otpService.verifyOtp(email, request.otp())) {
            throw new IllegalArgumentException(
                    "Mã OTP không chính xác."
            );
        }

        account.setIsEmailVerified(true);
        accountRepository.save(account);

        // Chỉ xóa OTP sau khi DB đã cập nhật thành công.
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        deleteOtp(email);
                    }
                }
        );

        return new MessageResponse(
                "Xác thực email thành công. Vui lòng đăng nhập."
        );
    }

    @Override
    @Transactional
    public OtpResponse resendOtp(ResendOtpRequest request) {
        String email = request.email();

        Account account = accountRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tài khoản không tồn tại."
                ));

        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Tài khoản đã bị khóa."
            );
        }

        if (Boolean.TRUE.equals(account.getIsEmailVerified())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email đã được xác thực. Vui lòng đăng nhập."
            );
        }

        String otp = otpService.generateOtp();
        Instant issuedAt = Instant.now();

        otpService.saveOtp(email, otp);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int completionStatus) {
                        if (completionStatus == STATUS_ROLLED_BACK) {
                            deleteOtp(email);
                        }
                    }
                }
        );

        emailService.sendVerificationOtp(email, otp);

        return new OtpResponse(
                "Đã gửi lại mã OTP đến email của bạn.",
                email,
                issuedAt.plusSeconds(expirationSeconds),
                issuedAt.plusSeconds(resendSeconds)
        );
    }

    private void deleteOtp(String email) {
        try {
            otpService.deleteOtp(email);
        } catch (DataAccessException ex) {
            log.warn(
                    "Không thể xóa OTP: {}",
                    ex.getClass().getSimpleName()
            );
        }
    }
}
