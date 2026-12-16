package nhom03.natfuticket.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import nhom03.natfuticket.controller.AuthController;
import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.ErrorResponse;
import nhom03.natfuticket.dto.response.OtpResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.exception.GlobalExceptionHandler;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RegistrationTests {

    private static final String EMAIL = "customer@natfu.test";
    private static final String PASSWORD = "Phuc1234";

    private AnnotationConfigApplicationContext context;
    private LocalValidatorFactoryBean validator;
    private AccountRepository accounts;
    private UserRepository users;
    private OtpService otp;
    private EmailService email;
    private PasswordEncoder encoder;
    private TestTransactionManager transactions;
    private AuthService auth;
    private MockMvc mvc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        users = mock(UserRepository.class);
        otp = mock(OtpService.class);
        email = mock(EmailService.class);
        encoder = new BCryptPasswordEncoder();
        transactions = new TestTransactionManager();

        context = new AnnotationConfigApplicationContext();
        org.springframework.test.context.support.TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.access-token-expiration-ms=900000",
                "app.jwt.refresh-token-expiration-ms=604800000");
        context.registerBean(AccountRepository.class, () -> accounts);
        context.registerBean(UserRepository.class, () -> users);
        context.registerBean(OtpService.class, () -> otp);
        context.registerBean(EmailService.class, () -> email);
        context.registerBean(PasswordEncoder.class, () -> encoder);
        context.registerBean(org.springframework.data.redis.core.StringRedisTemplate.class,
                () -> mock(org.springframework.data.redis.core.StringRedisTemplate.class));
        context.registerBean(nhom03.natfuticket.repository.RefreshTokenRepository.class,
                () -> mock(nhom03.natfuticket.repository.RefreshTokenRepository.class));
        context.registerBean(nhom03.natfuticket.security.JwtService.class,
                () -> mock(nhom03.natfuticket.security.JwtService.class));
        context.registerBean(jakarta.persistence.EntityManager.class,
                () -> mock(jakarta.persistence.EntityManager.class));
        context.registerBean("transactionManager", TestTransactionManager.class, () -> transactions);
        context.register(TransactionConfiguration.class, AuthServiceImpl.class);
        context.refresh();
        auth = context.getBean(AuthService.class);

        when(accounts.saveAndFlush(any(Account.class))).thenAnswer(call -> {
            Account account = call.getArgument(0);
            account.setAccountId(100L);
            return account;
        });
        when(users.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));
        when(otp.generateOtp()).thenReturn("012345");

        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth, mock(CookieService.class),
                        context.getBean(nhom03.natfuticket.security.JwtService.class), mock(CsrfTokenRepository.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void closeContext() {
        validator.close();
        context.close();
        assertFalse(TransactionSynchronizationManager.isSynchronizationActive());
    }

    @Test
    void registersPendingCustomerUsingBcryptAndCommitsWithoutReturningSecrets() throws Exception {
        // Kiểm tra: tạo CUSTOMER chờ xác minh bằng mật khẩu BCrypt và không lộ bí mật.
        assertTrue(AopUtils.isAopProxy(auth));
        Instant before = Instant.now();
        MvcResult result = postRegistration(validRequest()).andExpect(status().isCreated()).andReturn();
        Instant after = Instant.now();

        OtpResponse response = mapper.readValue(body(result), OtpResponse.class);
        assertEquals(EMAIL, response.email());
        assertFalse(response.expiresAt().isBefore(before.plusSeconds(300)));
        assertFalse(response.expiresAt().isAfter(after.plusSeconds(300)));
        assertEquals(240, response.expiresAt().getEpochSecond() - response.resendAt().getEpochSecond());
        assertEquals(1, transactions.commits);
        assertEquals(0, transactions.rollbacks);

        ArgumentCaptor<Account> accountCaptor = ArgumentCaptor.forClass(Account.class);
        verify(accounts).saveAndFlush(accountCaptor.capture());
        Account account = accountCaptor.getValue();
        assertEquals(EMAIL, account.getEmail());
        assertEquals(RoleEnum.CUSTOMER, account.getRole());
        assertTrue(account.getIsActive());
        assertFalse(account.getIsEmailVerified());
        assertEquals(0L, account.getSessionVersion());
        assertNotEquals(PASSWORD, account.getPasswordHash());
        assertTrue(encoder.matches(PASSWORD, account.getPasswordHash()));

        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(userCaptor.capture());
        assertSame(account, userCaptor.getValue().getAccount());
        assertSame(userCaptor.getValue(), account.getUser());
        assertEquals("Nguyễn Văn Phúc", userCaptor.getValue().getFullName());
        assertEquals("0901234567", userCaptor.getValue().getPhone());
        verify(otp).saveOtp(EMAIL, "012345");
        verify(email).sendVerificationOtp(EMAIL, "012345");
        verify(otp, never()).deleteOtp(anyString());

        assertFalse(body(result).contains(PASSWORD));
        assertFalse(body(result).contains("012345"));
        assertFalse(body(result).contains("requiresEmailVerification"));
        assertEquals(4, mapper.readTree(body(result)).size());
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
    }

    @Test
    void duplicateEmailReturns409WithoutCreatingRecordsOrSendingOtp() throws Exception {
        // Kiểm tra: không tạo tài khoản hoặc gửi OTP khi email trùng.
        when(accounts.existsByEmailIgnoreCase(EMAIL)).thenReturn(true);

        MvcResult result = postRegistration(validRequest()).andExpect(status().isConflict()).andReturn();
        assertEquals(409, error(result).status());
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(users, otp, email);
        assertEquals(1, transactions.rollbacks);
    }

    @Test
    void concurrentEmailConstraintFailureReturns409BeforeOtpOrMail() throws Exception {
        // Kiểm tra: xử lý tranh chấp email trước khi gửi OTP và mail.
        when(accounts.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("private-database-marker"));

        MvcResult result = postRegistration(validRequest()).andExpect(status().isConflict()).andReturn();
        assertFalse(body(result).contains("private-database-marker"));
        verifyNoInteractions(users, otp, email);
        assertEquals(1, transactions.rollbacks);
    }

    @Test
    void passwordMismatchReturns400WithoutCreatingRecords() throws Exception {
        // Kiểm tra: từ chối mật khẩu xác nhận không khớp.
        RegisterRequest request = new RegisterRequest("Nguyễn Văn Phúc", EMAIL,
                "0901234567", PASSWORD, "Different123");

        MvcResult result = postRegistration(request).andExpect(status().isBadRequest()).andReturn();
        assertEquals("Mật khẩu xác nhận không khớp.", error(result).message());
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(users, otp, email);
    }

    @Test
    void validatesReportPasswordPolicyWithoutRequiringSpecialCharacter() throws Exception {
        // Kiểm tra: áp dụng quy tắc mật khẩu mà không bắt buộc ký tự đặc biệt.
        for (String password : new String[]{"abcdef12", "ABCDEF12", "Abcdefgh", "Abc123"}) {
            RegisterRequest request = new RegisterRequest("Nguyễn Văn Phúc", EMAIL,
                    "0901234567", password, password);
            MvcResult result = postRegistration(request).andExpect(status().isBadRequest()).andReturn();
            assertTrue(error(result).validationErrors().containsKey("password"));
        }
        verifyNoInteractions(accounts, users, otp, email);
    }

    @Test
    void rejectsPasswordsOverBcryptUtf8ByteLimit() throws Exception {
        // Kiểm tra: từ chối mật khẩu vượt giới hạn byte BCrypt.
        String password = "Aa1" + "ế".repeat(24);
        RegisterRequest request = new RegisterRequest("Nguyễn Văn Phúc", EMAIL,
                "0901234567", password, password);

        MvcResult result = postRegistration(request).andExpect(status().isBadRequest()).andReturn();
        assertEquals("Mật khẩu không được vượt quá 72 byte UTF-8.", error(result).message());
        verify(accounts, never()).saveAndFlush(any());
        verifyNoInteractions(users, otp, email);
    }

    @Test
    void validationErrorsUseSharedResponseAndNeverLogRejectedPassword() throws Exception {
        // Kiểm tra: trả lỗi xác thực chung và không ghi log mật khẩu.
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            RegisterRequest request = new RegisterRequest(" ", "invalid-email",
                    "wrong-phone", "password-secret-marker", "");
            MvcResult result = postRegistration(request).andExpect(status().isBadRequest()).andReturn();
            ErrorResponse response = error(result);
            assertEquals("Bad Request", response.error());
            assertEquals("/api/auth/register", response.path());
            assertNotNull(response.timestamp());
            assertEquals(Set.of("fullName", "email", "phone", "password", "confirmation"),
                    response.validationErrors().keySet());
            assertFalse(body(result).contains("password-secret-marker"));
            assertTrue(appender.list.stream().noneMatch(event ->
                    event.getFormattedMessage().contains("password-secret-marker")));
            verifyNoInteractions(accounts, users, otp, email);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void malformedJsonAndMissingBodyReturnShared400WithoutCallingService() throws Exception {
        // Kiểm tra: từ chối JSON sai hoặc body trống trước khi gọi Service.
        for (String json : new String[]{"{invalid", ""}) {
            MvcResult result = mvc.perform(post("/api/auth/register")
                            .contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest()).andReturn();
            assertEquals(400, error(result).status());
            assertNull(error(result).validationErrors());
        }
        verifyNoInteractions(accounts, users, otp, email);
    }

    @Test
    void userPersistenceFailureRollsBackBeforeOtpAndMail() {
        // Kiểm tra: rollback khi lưu hồ sơ lỗi trước bước OTP và mail.
        when(users.saveAndFlush(any(User.class)))
                .thenThrow(new DataAccessResourceFailureException("database-unavailable"));

        assertThrows(DataAccessResourceFailureException.class, () -> auth.register(validRequest()));
        assertEquals(1, transactions.rollbacks);
        assertEquals(0, transactions.commits);
        verifyNoInteractions(otp, email);
    }

    @Test
    void rejectedOtpSaveRollsBackAndDoesNotDeleteExistingOtpOrSendMail() {
        // Kiểm tra: giữ OTP hiện tại nếu bước tạo OTP mới bị từ chối.
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
                .when(otp).saveOtp(EMAIL, "012345");

        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> auth.register(validRequest()));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, failure.getStatusCode());
        assertEquals(1, transactions.rollbacks);
        verify(otp, never()).deleteOtp(anyString());
        verifyNoInteractions(email);
    }

    @Test
    void mailFailureTriggersRollbackAndOtpCleanup() throws Exception {
        // Kiểm tra: rollback và dọn OTP khi gửi mail đăng ký lỗi.
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP."))
                .when(email).sendVerificationOtp(EMAIL, "012345");

        MvcResult result = postRegistration(validRequest())
                .andExpect(status().isServiceUnavailable()).andReturn();
        assertEquals(503, error(result).status());
        assertEquals(0, transactions.commits);
        assertEquals(1, transactions.rollbacks);
        verify(otp).deleteOtp(EMAIL);
    }

    @Test
    void otpCleanupFailureDoesNotReplaceOriginalMailFailure() {
        // Kiểm tra: giữ lỗi gửi mail gốc khi dọn OTP cũng lỗi.
        ResponseStatusException mailFailure = new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP.");
        doThrow(mailFailure).when(email).sendVerificationOtp(EMAIL, "012345");
        doThrow(new DataAccessResourceFailureException("redis-unavailable"))
                .when(otp).deleteOtp(EMAIL);

        assertSame(mailFailure, assertThrows(ResponseStatusException.class,
                () -> auth.register(validRequest())));
        assertEquals(1, transactions.rollbacks);
        verify(otp).deleteOtp(EMAIL);
    }

    @Test
    void verifiesEmailAndDeletesOtpOnlyAfterCommitWithoutIssuingTokens() throws Exception {
        // Kiểm tra: xác minh email và chỉ xóa OTP sau commit.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(true);
        doAnswer(call -> {
            assertEquals(1, transactions.commits);
            assertTrue(account.getIsEmailVerified());
            return null;
        }).when(otp).deleteOtp(EMAIL);

        MvcResult result = postVerification("  CUSTOMER@NATFU.TEST  ", "012345")
                .andExpect(status().isOk()).andReturn();
        assertTrue(account.getIsEmailVerified());
        assertEquals(0L, account.getSessionVersion());
        verify(accounts).findByEmailForUpdate(EMAIL);
        verify(accounts).save(account);
        verify(otp).deleteOtp(EMAIL);
        verifyNoInteractions(email, users);
        assertEquals(1, mapper.readTree(body(result)).size());
        assertEquals("Xác thực email thành công. Vui lòng đăng nhập.",
                mapper.readTree(body(result)).get("message").asString());
        assertFalse(body(result).contains("012345"));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
    }

    @Test
    void missingAndLockedAccountsAreRejectedBeforeCheckingOtp() throws Exception {
        // Kiểm tra: từ chối tài khoản không tồn tại hoặc bị khóa trước khi kiểm tra OTP.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.empty());
        postVerification(EMAIL, "012345").andExpect(status().isNotFound());

        Account account = pendingAccount();
        account.setIsActive(false);
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        postVerification(EMAIL, "012345").andExpect(status().isForbidden());
        verifyNoInteractions(otp, email, users);
        verify(accounts, never()).save(any(Account.class));
    }

    @Test
    void invalidOrExpiredOtpReturns400AndNeverUpdatesOrDeletesAccountOtp() throws Exception {
        // Kiểm tra: không cập nhật tài khoản khi OTP sai hoặc hết hạn.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(false);

        MvcResult result = postVerification(EMAIL, "012345")
                .andExpect(status().isBadRequest()).andReturn();
        assertEquals("Mã OTP không chính xác.", error(result).message());
        assertFalse(account.getIsEmailVerified());
        assertEquals(1, transactions.rollbacks);
        verify(accounts, never()).save(any(Account.class));
        verify(otp, never()).deleteOtp(anyString());
    }

    @Test
    void repeatedVerificationStillChecksOtpWhenAccountIsAlreadyVerified() throws Exception {
        // Kiểm tra: kiểm tra lại OTP khi tài khoản đã xác minh.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(true, false);

        postVerification(EMAIL, "012345").andExpect(status().isOk());
        assertTrue(account.getIsEmailVerified());
        postVerification(EMAIL, "012345").andExpect(status().isBadRequest());

        verify(otp, times(2)).verifyOtp(EMAIL, "012345");
        verify(accounts, times(1)).save(account);
        verify(otp, times(1)).deleteOtp(EMAIL);
    }

    @Test
    void verificationReportsExpiredCodeAndAttemptLimitAsDistinctErrors() throws Exception {
        // Kiểm tra: phân biệt OTP hết hạn và vượt giới hạn nhập sai.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345"))
                .thenThrow(new IllegalArgumentException("Mã OTP đã hết hạn. Vui lòng yêu cầu mã mới."))
                .thenThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Bạn đã nhập sai OTP 5 lần. Vui lòng yêu cầu mã mới."));

        MvcResult expired = postVerification(EMAIL, "012345")
                .andExpect(status().isBadRequest()).andReturn();
        assertEquals("Mã OTP đã hết hạn. Vui lòng yêu cầu mã mới.", error(expired).message());

        MvcResult limit = postVerification(EMAIL, "012345")
                .andExpect(status().isTooManyRequests()).andReturn();
        assertEquals("Bạn đã nhập sai OTP 5 lần. Vui lòng yêu cầu mã mới.", error(limit).message());
        assertFalse(account.getIsEmailVerified());
        verify(accounts, never()).save(any(Account.class));
        verify(otp, never()).deleteOtp(anyString());
    }

    @Test
    void malformedVerificationFieldsReturnValidationErrorsBeforeAcquiringLock() throws Exception {
        // Kiểm tra: xác thực trường OTP trước khi khóa tài khoản.
        for (String code : new String[]{"12345", "1234567", "abcdef", "", "１２３４５６"}) {
            MvcResult result = postVerification(EMAIL, code)
                    .andExpect(status().isBadRequest()).andReturn();
            assertTrue(error(result).validationErrors().containsKey("otp"));
        }
        MvcResult invalidEmail = postVerification("invalid-email", "012345")
                .andExpect(status().isBadRequest()).andReturn();
        assertTrue(error(invalidEmail).validationErrors().containsKey("email"));
        verifyNoInteractions(accounts, otp, email, users);
    }

    @Test
    void verificationDatabaseFailureKeepsOtpForRetry() {
        // Kiểm tra: giữ OTP để thử lại khi DB lỗi lúc xác minh.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(true);
        when(accounts.save(account)).thenThrow(new DataAccessResourceFailureException("database-unavailable"));

        assertThrows(DataAccessResourceFailureException.class,
                () -> auth.verifyOtp(new VerifyOtpRequest(EMAIL, "012345")));
        assertEquals(1, transactions.rollbacks);
        verify(otp, never()).deleteOtp(anyString());
    }

    @Test
    void verificationCommitFailureDoesNotDeleteOtp() {
        // Kiểm tra: không xóa OTP khi commit xác minh thất bại.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(true);
        transactions.failCommit = true;
        transactions.setRollbackOnCommitFailure(true);

        assertThrows(TransactionSystemException.class,
                () -> auth.verifyOtp(new VerifyOtpRequest(EMAIL, "012345")));
        verify(otp, never()).deleteOtp(anyString());
        assertEquals(1, transactions.rollbacks);
    }

    @Test
    void cleanupFailureAfterVerificationStillReturnsSuccess() throws Exception {
        // Kiểm tra: vẫn trả thành công nếu dọn OTP sau commit lỗi.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        when(otp.verifyOtp(EMAIL, "012345")).thenReturn(true);
        doThrow(new DataAccessResourceFailureException("private-redis-marker"))
                .when(otp).deleteOtp(EMAIL);

        MvcResult result = postVerification(EMAIL, "012345").andExpect(status().isOk()).andReturn();
        assertEquals(1, transactions.commits);
        assertTrue(account.getIsEmailVerified());
        assertFalse(body(result).contains("private-redis-marker"));
    }

    @Test
    void resendsOtpForPendingAccountWithoutChangingAccountOrIssuingTokens() throws Exception {
        // Kiểm tra: gửi lại OTP cho tài khoản chờ mà không tạo token.
        Account account = pendingAccount();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        Instant before = Instant.now();

        MvcResult result = postResend("  CUSTOMER@NATFU.TEST  ")
                .andExpect(status().isOk()).andReturn();
        Instant after = Instant.now();
        OtpResponse response = mapper.readValue(body(result), OtpResponse.class);
        assertEquals(EMAIL, response.email());
        assertEquals("Đã gửi lại mã OTP đến email của bạn.", response.message());
        assertFalse(response.expiresAt().isBefore(before.plusSeconds(300)));
        assertFalse(response.expiresAt().isAfter(after.plusSeconds(300)));
        assertEquals(240, response.expiresAt().getEpochSecond() - response.resendAt().getEpochSecond());
        assertFalse(account.getIsEmailVerified());
        assertEquals(0L, account.getSessionVersion());
        verify(accounts).findByEmailForUpdate(EMAIL);
        verify(accounts, never()).save(any(Account.class));
        verify(accounts, never()).saveAndFlush(any(Account.class));
        verify(otp).saveOtp(EMAIL, "012345");
        verify(email).sendVerificationOtp(EMAIL, "012345");
        verify(otp, never()).deleteOtp(anyString());
        verifyNoInteractions(users);
        assertEquals(1, transactions.commits);
        assertEquals(4, mapper.readTree(body(result)).size());
        assertFalse(body(result).contains("012345"));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
    }

    @Test
    void resendRejectsMissingLockedAndVerifiedAccountsBeforeSending() throws Exception {
        // Kiểm tra: từ chối gửi lại cho tài khoản thiếu, bị khóa hoặc đã xác minh.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.empty());
        postResend(EMAIL).andExpect(status().isNotFound());

        Account account = pendingAccount();
        account.setIsActive(false);
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(account));
        postResend(EMAIL).andExpect(status().isForbidden());

        account.setIsActive(true);
        account.setIsEmailVerified(true);
        MvcResult verified = postResend(EMAIL).andExpect(status().isConflict()).andReturn();
        assertEquals("Email đã được xác thực. Vui lòng đăng nhập.", error(verified).message());
        verifyNoInteractions(otp, email, users);
    }

    @Test
    void resendValidatesEmailBeforeLookingUpAccount() throws Exception {
        // Kiểm tra: xác thực email trước khi tìm tài khoản để gửi lại.
        for (String address : new String[]{"invalid", "", "  "}) {
            MvcResult result = postResend(address).andExpect(status().isBadRequest()).andReturn();
            assertTrue(error(result).validationErrors().containsKey("email"));
        }
        verifyNoInteractions(accounts, otp, email, users);
    }

    @Test
    void resendDuringCooldownReturns429WithoutDeletingExistingCodeOrSendingMail() throws Exception {
        // Kiểm tra: không xóa mã cũ hoặc gửi mail khi còn thời gian chờ.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(pendingAccount()));
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                "Vui lòng chờ đủ 60 giây kể từ lần gửi trước."))
                .when(otp).saveOtp(EMAIL, "012345");

        MvcResult result = postResend(EMAIL).andExpect(status().isTooManyRequests()).andReturn();
        assertEquals("Vui lòng chờ đủ 60 giây kể từ lần gửi trước.", error(result).message());
        verify(otp, never()).deleteOtp(anyString());
        verifyNoInteractions(email);
        assertEquals(1, transactions.rollbacks);
    }

    @Test
    void resendMailFailureRollsBackAndCleansNewOtp() throws Exception {
        // Kiểm tra: rollback và dọn OTP mới khi gửi lại mail lỗi.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(pendingAccount()));
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP."))
                .when(email).sendVerificationOtp(EMAIL, "012345");

        MvcResult result = postResend(EMAIL).andExpect(status().isServiceUnavailable()).andReturn();
        assertEquals("Chưa thể gửi email OTP.", error(result).message());
        assertEquals(1, transactions.rollbacks);
        verify(otp).deleteOtp(EMAIL);
    }

    @Test
    void resendCleanupFailureDoesNotReplaceMailError() {
        // Kiểm tra: không thay lỗi gửi mail bằng lỗi dọn OTP.
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.of(pendingAccount()));
        ResponseStatusException mailFailure = new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP.");
        doThrow(mailFailure).when(email).sendVerificationOtp(EMAIL, "012345");
        doThrow(new DataAccessResourceFailureException("redis-unavailable"))
                .when(otp).deleteOtp(EMAIL);

        assertSame(mailFailure, assertThrows(ResponseStatusException.class,
                () -> auth.resendOtp(new ResendOtpRequest(EMAIL))));
        assertEquals(1, transactions.rollbacks);
    }

    private org.springframework.test.web.servlet.ResultActions postResend(String address) throws Exception {
        return mvc.perform(post("/api/auth/resend-otp").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new ResendOtpRequest(address))));
    }

    private Account pendingAccount() {
        Account account = new Account();
        account.setAccountId(100L);
        account.setEmail(EMAIL);
        return account;
    }

    private org.springframework.test.web.servlet.ResultActions postVerification(String address, String code)
            throws Exception {
        return mvc.perform(post("/api/auth/verify-otp").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(new VerifyOtpRequest(address, code))));
    }

    private RegisterRequest validRequest() {
        return new RegisterRequest("  Nguyễn Văn Phúc  ", "  CUSTOMER@NATFU.TEST  ",
                "0901 234 567", PASSWORD, PASSWORD);
    }

    private org.springframework.test.web.servlet.ResultActions postRegistration(RegisterRequest request)
            throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request)));
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ErrorResponse error(MvcResult result) throws Exception {
        return mapper.readValue(body(result), ErrorResponse.class);
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TransactionConfiguration {
        @org.springframework.context.annotation.Bean
        org.springframework.validation.beanvalidation.LocalValidatorFactoryBean serviceValidator() {
            return new org.springframework.validation.beanvalidation.LocalValidatorFactoryBean();
        }
    }



    static class TestTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;
        boolean failCommit;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (failCommit) throw new TransactionSystemException("test-commit-failure");
            commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
