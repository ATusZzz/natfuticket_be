package nhom03.natfuticket.service;

import jakarta.persistence.EntityManager;
import nhom03.natfuticket.controller.AuthController;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.OtpPurposeEnum;
import nhom03.natfuticket.exception.GlobalExceptionHandler;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ForgotPasswordTests {
    private static final String EMAIL = "reset@natfu.test";
    private static final String PASSWORD = "NewPassword123";
    private AnnotationConfigApplicationContext context;
    private LocalValidatorFactoryBean validator;
    private AccountRepository accounts;
    private RefreshTokenRepository tokens;
    private EmailService email;
    private OtpService otp;
    private BCryptPasswordEncoder encoder;
    private RegistrationTests.TestTransactionManager transactions;
    private AuthService auth;
    private MockMvc mvc;
    private Account account;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        tokens = mock(RefreshTokenRepository.class);
        email = mock(EmailService.class);
        otp = mock(OtpService.class);
        encoder = new BCryptPasswordEncoder();
        transactions = new RegistrationTests.TestTransactionManager();
        account = new Account();
        account.setAccountId(4L);
        account.setEmail(EMAIL);
        account.setPasswordHash(encoder.encode("Natfu@123"));
        account.setIsEmailVerified(true);
        account.setSessionVersion(6L);
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.generateOtp()).thenReturn("012345");
        when(otp.verifyOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD)).thenReturn(true);
        context = new AnnotationConfigApplicationContext();
        org.springframework.test.context.support.TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.access-token-expiration-ms=900000",
                "app.jwt.refresh-token-expiration-ms=604800000");
        context.registerBean(AccountRepository.class, () -> accounts);
        context.registerBean(RefreshTokenRepository.class, () -> tokens);
        context.registerBean(UserRepository.class, () -> mock(UserRepository.class));
        context.registerBean(EmailService.class, () -> email);
        context.registerBean(OtpService.class, () -> otp);
        context.registerBean(org.springframework.security.crypto.password.PasswordEncoder.class, () -> encoder);
        context.registerBean(EntityManager.class, () -> mock(EntityManager.class));
        context.registerBean(JwtService.class, () -> mock(JwtService.class));
        context.registerBean("transactionManager", RegistrationTests.TestTransactionManager.class, () -> transactions);
        context.register(RegistrationTests.TransactionConfiguration.class, AuthServiceImpl.class);
        context.refresh();
        auth = context.getBean(AuthService.class);
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(
                        auth, mock(CookieService.class), context.getBean(JwtService.class), mock(CsrfTokenRepository.class)))
                .setValidator(validator).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @AfterEach
    void close() {
        validator.close();
        context.close();
    }

    @Test
    void sendOtpNormalizesEmailAndPreservesPasswordAndSessions() throws Exception {
        // Kiểm tra: chuẩn hóa email và giữ mật khẩu, phiên khi gửi OTP.
        String hash = account.getPasswordHash();
        MvcResult result = send("  RESET@NATFU.TEST  ").andExpect(status().isOk()).andReturn();
        verify(otp).saveOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD);
        verify(email).sendPasswordResetOtp(EMAIL, "012345");
        verifyNoInteractions(tokens);
        verify(accounts, never()).saveAndFlush(any());
        verify(otp, never()).deleteOtp(anyString(), any());
        assertEquals(hash, account.getPasswordHash());
        assertEquals(6L, account.getSessionVersion());
        var json = mapper.readTree(body(result));
        assertEquals(4, json.size());
        assertEquals(EMAIL, json.get("email").asText());
        assertEquals(json.get("expiresAt").asText(), json.get("resendAt").asText());
        assertFalse(body(result).contains("012345"));
        assertEquals(0, result.getResponse().getCookies().length);
    }

    @Test
    void resetStoresBcryptRevokesSessionAndDeletesOtpOnlyAfterCommit() throws Exception {
        // Kiểm tra: băm mật khẩu mới, thu hồi phiên và xóa OTP sau commit.
        doAnswer(call -> {
            assertEquals(1, transactions.commits);
            verify(tokens).deleteAllByAccountId(4L);
            return null;
        }).when(otp).deleteOtp(EMAIL, OtpPurposeEnum.RESET_PASSWORD);
        MvcResult result = reset("012345", PASSWORD, PASSWORD).andExpect(status().isOk()).andReturn();
        assertTrue(encoder.matches(PASSWORD, account.getPasswordHash()));
        assertFalse(encoder.matches("Natfu@123", account.getPasswordHash()));
        assertEquals(7L, account.getSessionVersion());
        verify(otp).deleteOtp(EMAIL, OtpPurposeEnum.RESET_PASSWORD);
        assertEquals(1, mapper.readTree(body(result)).size());
        assertFalse(body(result).contains(PASSWORD));
        assertEquals(0, result.getResponse().getCookies().length);
    }

    @Test
    void consumedCodeCannotBeUsedAgain() throws Exception {
        // Kiểm tra: không sử dụng lại OTP đã dùng.
        AtomicBoolean available = new AtomicBoolean(true);
        when(otp.verifyOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD)).thenAnswer(call -> {
            if (!available.get()) throw new IllegalArgumentException("Mã OTP không còn hiệu lực. Vui lòng yêu cầu mã mới.");
            return true;
        });
        doAnswer(call -> { available.set(false); return null; })
                .when(otp).deleteOtp(EMAIL, OtpPurposeEnum.RESET_PASSWORD);
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isOk());
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        verify(tokens, times(1)).deleteAllByAccountId(4L);
        assertEquals(7L, account.getSessionVersion());
    }

    @Test
    void wrongOtpDoesNotChangePasswordOrSessions() throws Exception {
        // Kiểm tra: không đổi mật khẩu hoặc phiên khi OTP sai.
        reset("999999", PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        verifyNoInteractions(tokens, email);
        verify(accounts, never()).saveAndFlush(any());
        verify(otp, never()).deleteOtp(anyString(), any());
        assertTrue(encoder.matches("Natfu@123", account.getPasswordHash()));
    }

    @Test
    void expiredOtpUsesSpecificMessage() throws Exception {
        // Kiểm tra: báo lỗi riêng cho OTP hết hạn.
        when(otp.verifyOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD))
                .thenThrow(new IllegalArgumentException("Mã OTP không còn hiệu lực. Vui lòng yêu cầu mã mới."));
        MvcResult result = reset("012345", PASSWORD, PASSWORD).andExpect(status().isBadRequest()).andReturn();
        assertTrue(body(result).contains("Mã OTP không còn hiệu lực"));
        verifyNoInteractions(tokens, email);
    }

    @Test
    void attemptLimitReturns429WithoutChangingAccount() throws Exception {
        // Kiểm tra: giới hạn số lần nhập OTP và giữ nguyên tài khoản.
        when(otp.verifyOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đã nhập sai OTP 5 lần. Vui lòng yêu cầu mã mới."));
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isTooManyRequests());
        verifyNoInteractions(tokens, email);
        assertEquals(6L, account.getSessionVersion());
    }

    @Test
    void cooldownResponsePropagatesWithoutSendingAnotherEmail() throws Exception {
        // Kiểm tra: không gửi thêm email khi còn thời gian chờ.
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Bạn vừa yêu cầu mã OTP. Vui lòng chờ trước khi gửi lại."))
                .when(otp).saveOtp(EMAIL, "012345", OtpPurposeEnum.RESET_PASSWORD);
        send(EMAIL).andExpect(status().isTooManyRequests());
        verifyNoInteractions(email, tokens);
    }

    @Test
    void unknownEmailReturns404ForBothEndpoints() throws Exception {
        // Kiểm tra: trả 404 khi email chưa đăng ký.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.empty());
        send(EMAIL).andExpect(status().isNotFound());
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isNotFound());
        verifyNoInteractions(email, tokens, otp);
    }

    @Test
    void unverifiedAccountReturns403ForBothEndpoints() throws Exception {
        // Kiểm tra: từ chối tài khoản chưa xác minh email.
        account.setIsEmailVerified(false);
        send(EMAIL).andExpect(status().isForbidden());
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isForbidden());
        verifyNoInteractions(email, tokens, otp);
    }

    @Test
    void lockedAccountReturns403ForBothEndpoints() throws Exception {
        // Kiểm tra: từ chối tài khoản bị khóa.
        account.setIsActive(false);
        send(EMAIL).andExpect(status().isForbidden());
        reset("012345", PASSWORD, PASSWORD).andExpect(status().isForbidden());
        verifyNoInteractions(email, tokens, otp);
    }

    @Test
    void invalidEmailUsesSharedValidationErrors() throws Exception {
        // Kiểm tra: trả lỗi xác thực email theo mẫu chung.
        MvcResult result = send("invalid").andExpect(status().isBadRequest()).andReturn();
        assertTrue(mapper.readTree(body(result)).get("validationErrors").has("email"));
        verifyNoInteractions(accounts, email, tokens, otp);
    }

    @Test
    void invalidOtpAndWeakPasswordFailBeforeAccountLookup() throws Exception {
        // Kiểm tra: từ chối OTP và mật khẩu yếu trước khi đọc tài khoản.
        reset("12345", PASSWORD, PASSWORD).andExpect(status().isBadRequest());
        reset("012345", "onlylowercase", "onlylowercase").andExpect(status().isBadRequest());
        verifyNoInteractions(accounts, email, tokens, otp);
    }

    @Test
    void mismatchDoesNotConsumeOtp() throws Exception {
        // Kiểm tra: giữ OTP khi mật khẩu xác nhận không khớp.
        reset("012345", PASSWORD, "Different123").andExpect(status().isBadRequest());
        verifyNoInteractions(accounts, otp, tokens, email);
    }

    @Test
    void utf8PasswordOver72BytesIsRejected() {
        // Kiểm tra: từ chối mật khẩu vượt 72 byte UTF-8.
        String password = "Aa1" + "ệ".repeat(24);
        assertThrows(IllegalArgumentException.class,
                () -> auth.resetPassword(new ResetPasswordRequest(EMAIL, "012345", password, password)));
        verifyNoInteractions(accounts, otp, tokens, email);
    }

    @Test
    void mailFailureCleansResetOtpWithoutChangingPassword() throws Exception {
        // Kiểm tra: dọn OTP khi gửi mail lỗi và giữ mật khẩu cũ.
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP."))
                .when(email).sendPasswordResetOtp(EMAIL, "012345");
        send(EMAIL).andExpect(status().isServiceUnavailable());
        assertEquals(1, transactions.rollbacks);
        verify(otp).deleteOtp(EMAIL, OtpPurposeEnum.RESET_PASSWORD);
        verifyNoInteractions(tokens);
        assertTrue(encoder.matches("Natfu@123", account.getPasswordHash()));
    }

    @Test
    void databaseFailureKeepsOtpForRetry() {
        // Kiểm tra: giữ OTP để thử lại khi DB lỗi.
        doThrow(new DataIntegrityViolationException("test database failure"))
                .when(accounts).saveAndFlush(account);
        assertThrows(DataIntegrityViolationException.class,
                () -> auth.resetPassword(new ResetPasswordRequest(EMAIL, "012345", PASSWORD, PASSWORD)));
        assertEquals(1, transactions.rollbacks);
        verify(otp, never()).deleteOtp(anyString(), any());
        verifyNoInteractions(email, tokens);
    }

    private org.springframework.test.web.servlet.ResultActions send(String address) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new ForgotPasswordRequest(address))));
    }

    private org.springframework.test.web.servlet.ResultActions reset(String code, String password, String confirmation) throws Exception {
        return mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new ResetPasswordRequest(EMAIL, code, password, confirmation))));
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
