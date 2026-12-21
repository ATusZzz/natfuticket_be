package nhom03.natfuticket.service.impl;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.persistence.EntityManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.enums.OtpPurposeEnum;
import nhom03.natfuticket.dto.response.LoginResponse;
import nhom03.natfuticket.dto.response.MeResponse;
import nhom03.natfuticket.entity.RefreshToken;
import nhom03.natfuticket.logging.TransactionLog;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.security.JwtService;
import org.springframework.security.authentication.BadCredentialsException;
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
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final EmailService emailService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final EntityManager entityManager;
    private final Validator validator;

    @Value("${app.otp.expiration-seconds:300}")
    private long expirationSeconds;

    @Value("${app.otp.resend-seconds:60}")
    private long resendSeconds;

    @Value("${app.password-reset.resend-seconds:300}")
    private long passwordResetResendSeconds;

    @Override
    @Transactional
    public OtpResponse forgotPassword(ForgotPasswordRequest request) {
        String email = request.email();
        Account account = findAccountForPasswordReset(email);
        String otp = otpService.generateOtp();
        Instant issuedAt = Instant.now();
        otpService.saveOtp(email, otp, OtpPurposeEnum.RESET_PASSWORD);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int completionStatus) {
                        if (completionStatus == STATUS_ROLLED_BACK) {
                            deletePasswordResetOtp(email);
                        }
                    }
                }
        );

        emailService.sendPasswordResetOtp(account.getEmail(), otp);
        log.info("Đã gửi OTP đặt lại mật khẩu accountId={}", account.getAccountId());
        return new OtpResponse(
                "Mã OTP đặt lại mật khẩu đã được gửi đến email của bạn.",
                email,
                issuedAt.plusSeconds(expirationSeconds),
                issuedAt.plusSeconds(passwordResetResendSeconds)
        );
    }

    @Override
    @Transactional
    public MessageResponse changePassword(Long accountId, ChangePasswordRequest request) {
        // Kiểm tra mật khẩu hiện tại.
        validateField(request, "currentPassword");

        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Không tìm thấy tài khoản. Vui lòng đăng nhập lại."));
        entityManager.refresh(account);

        if (!passwordEncoder.matches(request.currentPassword(), account.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại không chính xác.");
        }

        // Kiểm tra mật khẩu mới.
        validateField(request, "newPassword");

        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "Mật khẩu mới quá dài. Vui lòng chọn mật khẩu ngắn hơn.");
        }
        if (passwordEncoder.matches(request.newPassword(), account.getPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại.");
        }

        // Kiểm tra xác nhận mật khẩu.
        validateField(request, "confirmPassword");

        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("Mật khẩu xác nhận không khớp.");
        }

        // Lưu mật khẩu mới và thu hồi phiên.
        account.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        account.setSessionVersion(account.getSessionVersion() + 1);
        accountRepository.saveAndFlush(account);
        refreshTokenRepository.deleteAllByAccountId(accountId);

        TransactionLog.afterCommit(() -> log.info("Đã đổi mật khẩu và thu hồi phiên accountId={}", accountId));
        return new MessageResponse("Đổi mật khẩu thành công. Vui lòng đăng nhập lại.");
    }

    private void validateField(ChangePasswordRequest request, String field) {
        Set<ConstraintViolation<ChangePasswordRequest>> errors =
                validator.validateProperty(request, field);
        if (!errors.isEmpty()) {
            throw new ConstraintViolationException(errors);
        }
    }

    @Override
    @Transactional
    public MessageResponse resetPassword(ResetPasswordRequest request) {
        String email = request.email();
        if (!request.password().equals(request.confirmation())) {
            throw new IllegalArgumentException("Mật khẩu xác nhận không khớp.");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu không được vượt quá 72 byte UTF-8.");
        }

        Account account = findAccountForPasswordReset(email);
        if (!otpService.verifyOtp(email, request.otp(), OtpPurposeEnum.RESET_PASSWORD)) {
            throw new IllegalArgumentException("Mã OTP không chính xác.");
        }

        account.setPasswordHash(passwordEncoder.encode(request.password()));
        account.setSessionVersion(account.getSessionVersion() + 1);
        accountRepository.saveAndFlush(account);
        refreshTokenRepository.deleteAllByAccountId(account.getAccountId());

        // Chỉ xóa OTP khi toàn bộ transaction DB đã commit thành công.
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        deletePasswordResetOtp(email);
                        log.info("Đã đặt lại mật khẩu và thu hồi phiên accountId={}", account.getAccountId());
                    }
                }
        );
        return new MessageResponse("Đặt lại mật khẩu thành công. Vui lòng đăng nhập.");
    }

    private Account findAccountForPasswordReset(String email) {
        Account account = accountRepository.findByEmailForUpdate(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Email chưa được đăng ký."));
        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản đã bị khóa.");
        }
        if (!Boolean.TRUE.equals(account.getIsEmailVerified())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Email chưa được xác thực. Vui lòng xác thực tài khoản "
                            + "trước khi yêu cầu cấp lại mật khẩu."
            );
        }
        return account;
    }

    private void deletePasswordResetOtp(String email) {
        try {
            otpService.deleteOtp(email, OtpPurposeEnum.RESET_PASSWORD);
        } catch (DataAccessException ex) {
            log.warn("Không thể xóa OTP đặt lại mật khẩu: {}", ex.getClass().getSimpleName());
        }
    }

    @Override
    @Transactional
    public LoginResponse login(LoginRequest request) {
        Account account = accountRepository.findByEmailForUpdate(request.email())
                .orElseThrow(() -> new BadCredentialsException("Email hoặc mật khẩu không chính xác."));

        entityManager.refresh(account);

        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw new BadCredentialsException("Email hoặc mật khẩu không chính xác.");
        }

        if (!Boolean.TRUE.equals(account.getIsActive())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản đã bị khóa.");
        }

        if (!Boolean.TRUE.equals(account.getIsEmailVerified())) {
            OtpResponse otpResponse = resendOtp(new ResendOtpRequest(account.getEmail()));
            return new LoginResponse(null, null, otpResponse);
        }

        long sessionVersion = account.getSessionVersion() + 1;
        account.setSessionVersion(sessionVersion);
        accountRepository.save(account);
        refreshTokenRepository.deleteAllByAccountId(account.getAccountId());

        String accessToken = jwtService.generateAccessToken(
                account.getAccountId(), account.getEmail(), account.getRole(), sessionVersion);
        String refreshToken = jwtService.generateRefreshToken(
                account.getAccountId(), account.getEmail(), account.getRole(), sessionVersion);

        RefreshToken token = new RefreshToken();
        token.setRefreshToken(refreshToken);
        token.setAccount(account);
        token.setExpiryDate(jwtService.extractClaims(refreshToken, false).getExpiration().toInstant());
        refreshTokenRepository.save(token);

        TransactionLog.afterCommit(() -> log.info("Đăng nhập thành công accountId={} role={}",
                account.getAccountId(), account.getRole()));
        return new LoginResponse(accessToken, refreshToken, null);
    }

    @Override
    @Transactional
    public String refreshAccessToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) throw invalidSession();

        Claims claims;
        Long accountId;
        Long sessionVersion;
        try {
            claims = jwtService.extractClaims(refreshToken, false);
            accountId = claims.get("uid", Long.class);
            sessionVersion = claims.get("sessionVersion", Long.class);
        } catch (JwtException | IllegalArgumentException ex) {
            throw invalidSession();
        }
        if (accountId == null || sessionVersion == null) throw invalidSession();

        // Dùng cùng khóa tài khoản với đăng nhập và đăng xuất để xác minh đúng phiên hiện hành.
        Account account = accountRepository.findByIdForUpdate(accountId).orElseThrow(this::invalidSession);
        entityManager.refresh(account);
        if (!Boolean.TRUE.equals(account.getIsActive())
                || !Boolean.TRUE.equals(account.getIsEmailVerified())
                || !account.getEmail().equals(claims.getSubject())
                || !sessionVersion.equals(account.getSessionVersion())) {
            throw invalidSession();
        }

        RefreshToken saved = refreshTokenRepository.findByRefreshToken(refreshToken)
                .orElseThrow(this::invalidSession);
        if (!accountId.equals(saved.getAccount().getAccountId()) || !saved.getExpiryDate().isAfter(Instant.now())) {
            throw invalidSession();
        }
        return jwtService.generateAccessToken(accountId, account.getEmail(), account.getRole(), sessionVersion);
    }

    private ResponseStatusException invalidSession() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không còn hợp lệ.");
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponse me(Long accountId) {
        return accountRepository.findMeByAccountId(accountId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không còn hợp lệ."));
    }

    @Override
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) return;

        RefreshToken token = refreshTokenRepository.findByRefreshToken(refreshToken).orElse(null);
        if (token == null) return;

        Account account = accountRepository.findByIdForUpdate(token.getAccount().getAccountId()).orElse(null);
        // Phiên cũ đăng xuất không được thu hồi phiên mới vừa đăng nhập ở nơi khác.
        if (account == null || refreshTokenRepository.findByRefreshToken(refreshToken).isEmpty()) return;

        entityManager.refresh(account);
        account.setSessionVersion(account.getSessionVersion() + 1);
        accountRepository.save(account);
        refreshTokenRepository.deleteAllByAccountId(account.getAccountId());
        TransactionLog.afterCommit(() -> log.info("Đã đăng xuất và thu hồi phiên accountId={}", account.getAccountId()));
    }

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
        TransactionLog.afterCommit(() -> log.info("Đã đăng ký tài khoản chờ xác thực accountId={}",
                account.getAccountId()));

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
                        log.info("Đã xác thực tài khoản accountId={}", account.getAccountId());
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
        log.debug("Đã gửi lại OTP xác thực accountId={}", account.getAccountId());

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
