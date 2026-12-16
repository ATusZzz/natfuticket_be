package nhom03.natfuticket.service;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import nhom03.natfuticket.controller.AuthController;
import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.response.MeResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.RefreshToken;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.exception.GlobalExceptionHandler;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import nhom03.natfuticket.service.impl.CookieServiceImpl;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LoginTests {
    private static final String EMAIL = "member@natfu.test";
    private static final String PASSWORD = "Natfu@123";
    private AnnotationConfigApplicationContext context;
    private LocalValidatorFactoryBean validator;
    private AccountRepository accounts;
    private RefreshTokenRepository tokens;
    private OtpService otp;
    private EmailService email;
    private EntityManager entityManager;
    private RegistrationTests.TestTransactionManager transactions;
    private AuthService auth;
    private JwtService jwt;
    private Account account;
    private MockMvc mvc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        tokens = mock(RefreshTokenRepository.class);
        otp = mock(OtpService.class);
        email = mock(EmailService.class);
        entityManager = mock(EntityManager.class);
        transactions = new RegistrationTests.TestTransactionManager();
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        account = new Account();
        account.setAccountId(4L);
        account.setEmail(EMAIL);
        account.setPasswordHash(encoder.encode(PASSWORD));
        account.setIsEmailVerified(true);
        account.setSessionVersion(6L);
        when(accounts.findByEmailForUpdate(anyString())).thenReturn(Optional.of(account));
        when(accounts.findByIdForUpdate(4L)).thenReturn(Optional.of(account));
        when(otp.generateOtp()).thenReturn("012345");

        context = new AnnotationConfigApplicationContext();
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.secret.access=test-access-only-key-at-least-32-bytes-123456789",
                "app.jwt.secret.refresh=test-refresh-only-key-at-least-32-bytes-987654321",
                "app.jwt.access-token-expiration-ms=900000",
                "app.jwt.refresh-token-expiration-ms=604800000");
        context.registerBean(AccountRepository.class, () -> accounts);
        context.registerBean(RefreshTokenRepository.class, () -> tokens);
        context.registerBean(UserRepository.class, () -> mock(UserRepository.class));
        context.registerBean(OtpService.class, () -> otp);
        context.registerBean(EmailService.class, () -> email);
        context.registerBean(EntityManager.class, () -> entityManager);
        context.registerBean(PasswordEncoder.class, () -> encoder);
        context.registerBean(org.springframework.data.redis.core.StringRedisTemplate.class,
                () -> mock(org.springframework.data.redis.core.StringRedisTemplate.class));
        context.registerBean("transactionManager", RegistrationTests.TestTransactionManager.class,
                () -> transactions);
        context.register(RegistrationTests.TransactionConfiguration.class,
                AuthServiceImpl.class, JwtService.class, CookieServiceImpl.class);
        context.refresh();
        auth = context.getBean(AuthService.class);
        jwt = context.getBean(JwtService.class);
        validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(
                        auth, context.getBean(CookieService.class), jwt, mock(CsrfTokenRepository.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).setValidator(validator).build();
    }

    @AfterEach
    void close() {
        validator.close();
        context.close();
    }

    @ParameterizedTest
    @EnumSource(value = RoleEnum.class, names = {"CUSTOMER", "ORGANIZER", "ADMIN"})
    void verifiedLoginCommitsNewSessionAndReturnsOnlyMessage(RoleEnum role) throws Exception {
        // Kiểm tra: tạo phiên mới cho tài khoản đã xác minh mà không lộ token trong body.
        account.setRole(role);
        MvcResult result = login(new LoginRequest("  MEMBER@NATFU.TEST  ", PASSWORD))
                .andExpect(status().isOk()).andReturn();
        assertEquals("{\"message\":\"Đăng nhập thành công.\"}", body(result));
        assertEquals(7L, account.getSessionVersion());
        assertEquals(1, transactions.commits);
        verify(entityManager).refresh(account);
        verify(accounts).findByEmailForUpdate(EMAIL);
        verify(tokens).deleteAllByAccountId(4L);
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        var access = result.getResponse().getCookie("access_token");
        var refresh = result.getResponse().getCookie("refresh_token");
        assertNotNull(access);
        assertNotNull(refresh);
        assertEquals("/", access.getPath());
        assertEquals("/api/auth", refresh.getPath());
        assertTrue(access.isHttpOnly());
        assertTrue(refresh.isHttpOnly());
        assertFalse(access.getSecure());
        assertEquals("Lax", access.getAttribute("SameSite"));
        assertEquals(900, access.getMaxAge());
        assertEquals(604800, refresh.getMaxAge());
        assertEquals(refresh.getValue(), saved.getValue().getRefreshToken());
        assertEquals(jwt.extractClaims(refresh.getValue(), false).getExpiration().toInstant(),
                saved.getValue().getExpiryDate());
        assertEquals(7L, jwt.extractClaims(access.getValue(), true).get("sessionVersion", Long.class));
        assertEquals(role.name(), jwt.extractClaims(access.getValue(), true).get("role", String.class));
        verifyNoInteractions(otp, email);
    }

    @Test
    void refreshIssuesOnlyAnAccessCookieForAnActiveSession() throws Exception {
        // Kiểm tra: refresh token hợp lệ chỉ cấp lại access cookie.
        String refresh = jwt.generateRefreshToken(4L, EMAIL, account.getRole(), account.getSessionVersion());
        RefreshToken saved = new RefreshToken();
        saved.setAccount(account);
        saved.setExpiryDate(Instant.now().plusSeconds(600));
        when(tokens.findByRefreshToken(refresh)).thenReturn(Optional.of(saved));

        var result = mvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", refresh)))
                .andExpect(status().isNoContent()).andExpect(content().string("")).andReturn();

        var access = result.getResponse().getCookie("access_token");
        assertNotNull(access);
        assertTrue(access.isHttpOnly());
        assertNull(result.getResponse().getCookie("refresh_token"));
        assertEquals(6L, jwt.extractClaims(access.getValue(), true).get("sessionVersion", Long.class));
    }

    @Test
    void refreshRejectsARevokedOrReplacedSession() throws Exception {
        // Kiểm tra: refresh token bị thu hồi hoặc thuộc phiên cũ không cấp access cookie.
        String refresh = jwt.generateRefreshToken(4L, EMAIL, account.getRole(), account.getSessionVersion());
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", refresh)))
                .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist("access_token"));

        account.setSessionVersion(7L);
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie("refresh_token", refresh)))
                .andExpect(status().isUnauthorized()).andExpect(cookie().doesNotExist("access_token"));
    }

    @Test
    void pendingLoginSendsOtpBeforeReturning202WithoutCreatingTokens() throws Exception {
        // Kiểm tra: gửi OTP cho tài khoản chưa xác minh và chưa tạo token.
        account.setIsEmailVerified(false);
        MvcResult result = login(new LoginRequest(EMAIL, PASSWORD))
                .andExpect(status().isAccepted()).andReturn();
        assertEquals(EMAIL, mapper.readTree(body(result)).get("email").asText());
        assertEquals(4, mapper.readTree(body(result)).size());
        assertFalse(body(result).contains("012345"));
        assertFalse(body(result).contains(PASSWORD));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
        assertEquals(6L, account.getSessionVersion());
        verify(otp).saveOtp(EMAIL, "012345");
        verify(email).sendVerificationOtp(EMAIL, "012345");
        verifyNoInteractions(tokens);
        assertEquals(1, transactions.commits);
    }

    @Test
    void pendingLoginCooldownReturns429WithoutSendingOrDeletingExistingOtp() throws Exception {
        // Kiểm tra: giữ OTP đang có khi còn thời gian chờ.
        account.setIsEmailVerified(false);
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Vui lòng chờ đủ 60 giây."))
                .when(otp).saveOtp(EMAIL, "012345");
        login(new LoginRequest(EMAIL, PASSWORD)).andExpect(status().isTooManyRequests());
        verify(otp, never()).deleteOtp(anyString());
        verifyNoInteractions(email, tokens);
    }

    @Test
    void pendingMailFailureRollsBackAndCleansOtp() throws Exception {
        // Kiểm tra: rollback và dọn OTP khi gửi mail xác minh lỗi.
        account.setIsEmailVerified(false);
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email OTP."))
                .when(email).sendVerificationOtp(EMAIL, "012345");
        login(new LoginRequest(EMAIL, PASSWORD)).andExpect(status().isServiceUnavailable());
        verify(otp).deleteOtp(EMAIL);
        verifyNoInteractions(tokens);
        assertEquals(1, transactions.rollbacks);
    }

    @Test
    void incorrectPasswordAndUnknownEmailHaveSame401AndNeverSendOtp() throws Exception {
        // Kiểm tra: báo lỗi thống nhất cho sai mật khẩu và email không tồn tại.
        account.setIsEmailVerified(false);
        MvcResult wrong = login(new LoginRequest(EMAIL, "wrong-password"))
                .andExpect(status().isUnauthorized()).andReturn();
        when(accounts.findByEmailForUpdate(EMAIL)).thenReturn(Optional.empty());
        MvcResult missing = login(new LoginRequest(EMAIL, PASSWORD))
                .andExpect(status().isUnauthorized()).andReturn();
        assertEquals(mapper.readTree(body(wrong)).get("message"), mapper.readTree(body(missing)).get("message"));
        assertEquals(401, mapper.readTree(body(wrong)).get("status").asInt());
        verifyNoInteractions(otp, email, tokens);
    }

    @Test
    void lockedAccountDoesNotCreateSession() throws Exception {
        // Kiểm tra: không tạo phiên cho tài khoản bị khóa.
        account.setIsActive(false);
        login(new LoginRequest(EMAIL, PASSWORD)).andExpect(status().isForbidden());
        verifyNoInteractions(otp, email, tokens);
    }

    @Test
    void validationReturnsFieldErrorsAndUtf8LimitDoesNotReachBcrypt() throws Exception {
        // Kiểm tra: xác thực dữ liệu và giới hạn UTF-8 trước BCrypt.
        MvcResult invalid = login(new LoginRequest("invalid", ""))
                .andExpect(status().isBadRequest()).andReturn();
        assertTrue(mapper.readTree(body(invalid)).get("validationErrors").has("email"));
        assertTrue(mapper.readTree(body(invalid)).get("validationErrors").has("password"));
        login(new LoginRequest(EMAIL, "ắ".repeat(25))).andExpect(status().isUnauthorized());
        verifyNoInteractions(otp, email, tokens);
    }

    @Test
    void failedCommitNeverWritesAuthenticationCookies() {
        // Kiểm tra: không ghi cookie nếu commit thất bại.
        transactions.failCommit = true;
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        AuthController controller = new AuthController(auth, context.getBean(CookieService.class), jwt, mock(CsrfTokenRepository.class));
        assertThrows(Exception.class, () -> controller.login(new LoginRequest(EMAIL, PASSWORD),
                new org.springframework.mock.web.MockHttpServletRequest(), response));
        assertEquals(0, response.getCookies().length);
    }

    @Test
    void previousAccessTokenVersionIsReplacedByNewLogin() {
        // Kiểm tra: thay phiên cũ bằng phiên đăng nhập mới.
        String previous = jwt.generateAccessToken(4L, EMAIL, account.getRole(), 6L);
        var result = auth.login(new LoginRequest(EMAIL, PASSWORD));
        assertNotEquals(jwt.extractClaims(previous, true).get("sessionVersion", Long.class), account.getSessionVersion());
        assertEquals(account.getSessionVersion(), jwt.extractClaims(result.accessToken(), true).get("sessionVersion", Long.class));
    }

    @Test
    void meUsesAuthenticatedAccountIdAndReturnsAvatarWithoutSecrets() throws Exception {
        // Kiểm tra: trả hồ sơ theo tài khoản đang đăng nhập và không lộ bí mật.
        when(accounts.findMeByAccountId(4L)).thenReturn(Optional.of(new MeResponse(
                4L, 10L, EMAIL, RoleEnum.CUSTOMER, "Khách hàng", "0901234567", "https://example.test/avatar.jpg")));
        var principal = new CustomerUserDetails(account);
        var authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        MvcResult result = mvc.perform(get("/api/auth/me").principal(authentication))
                .andExpect(status().isOk()).andReturn();
        assertEquals(7, mapper.readTree(body(result)).size());
        assertTrue(body(result).contains("https://example.test/avatar.jpg"));
        assertFalse(body(result).contains("password"));
        verify(accounts).findMeByAccountId(4L);
    }

    @Test
    void unavailableMeReturns401() {
        // Kiểm tra: trả 401 khi không lấy được phiên.
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class,
                () -> auth.me(4L)).getStatusCode());
    }

    @Test
    void logoutRevokesCurrentSessionAndRemovesCookiesUsingOriginalPaths() throws Exception {
        // Kiểm tra: thu hồi phiên và xóa cookie đúng đường dẫn khi đăng xuất.
        RefreshToken token = new RefreshToken();
        token.setAccount(account);
        token.setRefreshToken("current-refresh");
        when(tokens.findByRefreshToken("current-refresh")).thenReturn(Optional.of(token));
        MvcResult result = mvc.perform(post("/api/auth/logout")
                        .cookie(new jakarta.servlet.http.Cookie("refresh_token", "current-refresh")))
                .andExpect(status().isNoContent()).andReturn();
        assertEquals(7L, account.getSessionVersion());
        verify(tokens).deleteAllByAccountId(4L);
        assertEquals("/", result.getResponse().getCookie("access_token").getPath());
        assertEquals("/api/auth", result.getResponse().getCookie("refresh_token").getPath());
        assertEquals(0, result.getResponse().getCookie("access_token").getMaxAge());
        assertEquals(0, result.getResponse().getCookie("refresh_token").getMaxAge());
    }

    @Test
    void oldLogoutCannotRevokeNewLoginSession() {
        // Kiểm tra: đăng xuất phiên cũ không thu hồi phiên mới.
        RefreshToken token = new RefreshToken();
        token.setAccount(account);
        when(tokens.findByRefreshToken("old-refresh"))
                .thenReturn(Optional.of(token), Optional.empty());
        auth.logout("old-refresh");
        assertEquals(6L, account.getSessionVersion());
        verify(tokens, never()).deleteAllByAccountId(anyLong());
        verify(accounts, never()).save(any());
    }

    @Test
    void logoutWithoutKnownRefreshIsIdempotent() {
        // Kiểm tra: đăng xuất lặp không gây lỗi khi refresh token không tồn tại.
        auth.logout(null);
        auth.logout("unknown-refresh");
        verify(accounts, never()).findByIdForUpdate(anyLong());
        assertEquals(6L, account.getSessionVersion());
    }

    private org.springframework.test.web.servlet.ResultActions login(LoginRequest request) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(mapper.writeValueAsString(request)));
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
