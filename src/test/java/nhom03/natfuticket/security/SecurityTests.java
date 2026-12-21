package nhom03.natfuticket.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import nhom03.natfuticket.controller.AuthController;
import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.OtpResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.dto.response.ErrorResponse;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.service.AuthService;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityTests {

    // Khóa chỉ dành cho test, không dùng secret trong .env.
    private static final String ACCESS_SECRET =
            "test-only-access-key-not-for-real-app-123456789-extra";
    private static final String REFRESH_SECRET =
            "test-only-refresh-key-not-for-real-app-987654321-extra";

    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private AccountRepository repository;
    private JwtService jwt;
    private Account account;

    @BeforeAll
    void startContext() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.secret.access=" + ACCESS_SECRET,
                "app.jwt.secret.refresh=" + REFRESH_SECRET,
                "app.jwt.access-token-expiration-ms=900000",
                "app.jwt.refresh-token-expiration-ms=604800000",
                "app.jwt.cookie.secure=false",
                "app.jwt.cookie.same-site=Lax",
                "app.cors.allowed-origins=http://localhost:5173,http://127.0.0.1:5173");
        context.register(TestConfiguration.class);
        context.refresh();

        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        repository = context.getBean(AccountRepository.class);
        jwt = context.getBean(JwtService.class);
    }

    @BeforeEach
    void resetAccount() {
        reset(repository, context.getBean(AuthService.class));
        account = new Account();
        account.setAccountId(4L);
        account.setEmail("customer4@natfu.test");
        account.setRole(RoleEnum.CUSTOMER);
        account.setSessionVersion(6L);
        account.setIsActive(true);
        account.setIsEmailVerified(true);
        account.setPasswordHash(
                "$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m");
        when(repository.findById(4L)).thenReturn(Optional.of(account));
        when(repository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.of(account));
    }

    @AfterAll
    void closeContext() {
        context.close();
    }

    private String accessToken() {
        return jwt.generateAccessToken(account.getAccountId(), account.getEmail(),
                account.getRole(), account.getSessionVersion());
    }

    private String refreshToken() {
        return jwt.generateRefreshToken(account.getAccountId(), account.getEmail(),
                account.getRole(), account.getSessionVersion());
    }

    private Cookie accessCookie() {
        return new Cookie("access_token", accessToken());
    }

    private Cookie csrfCookie() throws Exception {
        MvcResult result = mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent()).andReturn();
        return result.getResponse().getCookie("XSRF-TOKEN");
    }

    @Test
    void csrfJsonTokenSupportsWritesFromAllowedOrigin() throws Exception {
        String origin = "http://localhost:5173";
        MvcResult result = mvc.perform(get("/api/auth/csrf").param("format", "json")
                        .header("Origin", origin))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        Cookie csrf = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(csrf);
        var body = context.getBean(ObjectMapper.class).readTree(result.getResponse().getContentAsString());
        String token = body.path("token").asText();

        mvc.perform(post("/api/private/change").header("Origin", origin)
                        .cookie(csrf, accessCookie()).header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk());
    }

    @Test
    void csrfJsonAfterAuthenticationMatchesCookieForSubsequentWrites() throws Exception {
        String origin = "http://localhost:5173";
        Cookie previousCsrf = csrfCookie();
        Cookie currentAccess = accessCookie();
        MvcResult result = mvc.perform(get("/api/auth/csrf").param("format", "json")
                        .header("Origin", origin).cookie(previousCsrf, currentAccess))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist("XSRF-TOKEN")).andReturn();
        var body = context.getBean(ObjectMapper.class).readTree(result.getResponse().getContentAsString());
        String token = body.path("token").asText();
        assertTrue(previousCsrf.getValue().equals(token), "The JSON token must match the CSRF cookie");

        mvc.perform(post("/api/private/change").header("Origin", origin)
                        .cookie(previousCsrf, currentAccess).header("X-XSRF-TOKEN", token))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").header("Origin", origin)
                        .cookie(previousCsrf, currentAccess).header("X-XSRF-TOKEN", token))
                .andExpect(status().isNoContent()).andExpect(cookie().maxAge("XSRF-TOKEN", 0));
    }

    @Test
    void realLoginIsPublicButRequiresCsrfAndUsesCredentialPayload() throws Exception {
        var auth = context.getBean(AuthService.class);
        when(auth.login(any(nhom03.natfuticket.dto.request.LoginRequest.class)))
                .thenReturn(new nhom03.natfuticket.dto.response.LoginResponse(accessToken(), refreshToken(), null));
        Cookie csrf = csrfCookie();
        mvc.perform(post("/api/auth/login").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType("application/json")
                        .content("{\"email\":\"customer4@natfu.test\",\"password\":\"Natfu@123\"}"))
                .andExpect(status().isOk()).andExpect(cookie().httpOnly("access_token", true))
                .andExpect(cookie().path("refresh_token", "/api/auth"))
                .andExpect(cookie().maxAge("XSRF-TOKEN", 0));
    }

    @Test
    void forgotPasswordIsPublicWithExpiredAccessButStillRequiresCsrf() throws Exception {
        mvc.perform(post("/api/auth/forgot-password").contentType("application/json")
                        .content("{\"email\":\"customer4@natfu.test\"}"))
                .andExpect(status().isForbidden());
        var auth = context.getBean(AuthService.class);
        when(auth.forgotPassword(any(nhom03.natfuticket.dto.request.ForgotPasswordRequest.class)))
                .thenReturn(new OtpResponse("Đã gửi OTP.", "customer4@natfu.test",
                        Instant.now().plusSeconds(300), Instant.now().plusSeconds(300)));
        Cookie csrf = csrfCookie();
        mvc.perform(post("/api/auth/forgot-password").cookie(csrf, new Cookie("access_token", "expired"))
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType("application/json")
                        .content("{\"email\":\"customer4@natfu.test\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").exists())
                .andExpect(cookie().doesNotExist("access_token"))
                .andExpect(cookie().doesNotExist("refresh_token"));
        verify(auth).forgotPassword(new nhom03.natfuticket.dto.request.ForgotPasswordRequest("customer4@natfu.test"));
    }

    @Test
    void resetPasswordIsPublicWithExpiredAccessButStillRequiresCsrf() throws Exception {
        String json = "{\"email\":\"customer4@natfu.test\",\"otp\":\"012345\","
                + "\"password\":\"NewPassword123\",\"confirmation\":\"NewPassword123\"}";
        mvc.perform(post("/api/auth/reset-password").contentType("application/json").content(json))
                .andExpect(status().isForbidden());
        var auth = context.getBean(AuthService.class);
        when(auth.resetPassword(any(nhom03.natfuticket.dto.request.ResetPasswordRequest.class)))
                .thenReturn(new MessageResponse("Đặt lại mật khẩu thành công. Vui lòng đăng nhập."));
        Cookie csrf = csrfCookie();
        mvc.perform(post("/api/auth/reset-password").cookie(csrf, new Cookie("access_token", "expired"))
                        .header("X-XSRF-TOKEN", csrf.getValue()).contentType("application/json").content(json))
                .andExpect(status().isOk()).andExpect(cookie().doesNotExist("access_token"))
                .andExpect(cookie().doesNotExist("refresh_token"));
        verify(auth).resetPassword(new nhom03.natfuticket.dto.request.ResetPasswordRequest(
                "customer4@natfu.test", "012345", "NewPassword123", "NewPassword123"));
    }

    @Test
    void meRequiresValidCurrentSessionAndUsesPrincipalAccountId() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        when(context.getBean(AuthService.class).me(4L)).thenReturn(
                new nhom03.natfuticket.dto.response.MeResponse(
                        4L, 4L, account.getEmail(), account.getRole(), "Member", null, null));
        mvc.perform(get("/api/auth/me").cookie(accessCookie()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accountId").value(4));
        account.setSessionVersion(7L);
        String stale = jwt.generateAccessToken(4L, account.getEmail(), account.getRole(), 6L);
        mvc.perform(get("/api/auth/me").cookie(new Cookie("access_token", stale)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWorksWithExpiredAccessAndClearsScopedCookiesButStillRequiresCsrf() throws Exception {
        mvc.perform(post("/api/auth/logout")).andExpect(status().isForbidden());
        Cookie csrf = csrfCookie();
        mvc.perform(post("/api/auth/logout").cookie(csrf,
                                new Cookie("access_token", "expired"), new Cookie("refresh_token", "raw-refresh"))
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent()).andExpect(cookie().maxAge("access_token", 0))
                .andExpect(cookie().path("refresh_token", "/api/auth"))
                .andExpect(cookie().maxAge("refresh_token", 0));
        verify(context.getBean(AuthService.class)).logout("raw-refresh");
    }

    @Test
    void registrationEndpointIsPublicAndAcceptsCookieCsrfHeader() throws Exception {
        AuthService authService = context.getBean(AuthService.class);
        Instant issuedAt = Instant.now();
        when(authService.register(any(RegisterRequest.class))).thenReturn(new OtpResponse(
                "Đã gửi OTP.", "customer@natfu.test",
                issuedAt.plusSeconds(300), issuedAt.plusSeconds(60)));
        Cookie csrf = csrfCookie();
        assertNotNull(csrf);

        MvcResult result = mvc.perform(post("/api/auth/register")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType("application/json")
                        .content("""
                                {"fullName":"Nguyễn Văn Phúc","email":"customer@natfu.test",
                                 "phone":"0901234567","password":"Phuc1234","confirmation":"Phuc1234"}
                                """))
                .andExpect(status().isCreated()).andReturn();

        verify(authService).register(any(RegisterRequest.class));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void registrationWithoutCsrfIsBlockedBeforeCallingAuthService() throws Exception {
        mvc.perform(post("/api/auth/register").contentType("application/json")
                        .content("""
                                {"fullName":"Nguyễn Văn Phúc","email":"customer@natfu.test",
                                 "phone":"0901234567","password":"Phuc1234","confirmation":"Phuc1234"}
                                """))
                .andExpect(status().isForbidden());

        verifyNoInteractions(context.getBean(AuthService.class));
    }

    @Test
    void verifyOtpEndpointAcceptsAnonymousRequestsWithCsrfAndDoesNotIssueTokens() throws Exception {
        AuthService authService = context.getBean(AuthService.class);
        when(authService.verifyOtp(any(VerifyOtpRequest.class)))
                .thenReturn(new MessageResponse("Xác thực email thành công. Vui lòng đăng nhập."));
        Cookie csrf = csrfCookie();

        MvcResult result = mvc.perform(post("/api/auth/verify-otp")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType("application/json")
                        .content("""
                                {"email":"customer@natfu.test","otp":"012345"}
                                """))
                .andExpect(status().isOk()).andReturn();
        verify(authService).verifyOtp(any(VerifyOtpRequest.class));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void verifyOtpWithoutCsrfIsRejectedBeforeCallingAuthService() throws Exception {
        mvc.perform(post("/api/auth/verify-otp").contentType("application/json")
                        .content("""
                                {"email":"customer@natfu.test","otp":"012345"}
                                """))
                .andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(AuthService.class));
    }

    @Test
    void resendOtpIsPublicWithCsrfAndReturnsDeadlinesWithoutAuthCookies() throws Exception {
        AuthService authService = context.getBean(AuthService.class);
        Instant issuedAt = Instant.now();
        when(authService.resendOtp(any(ResendOtpRequest.class))).thenReturn(new OtpResponse(
                "Đã gửi lại mã OTP đến email của bạn.", "customer@natfu.test",
                issuedAt.plusSeconds(300), issuedAt.plusSeconds(60)));
        Cookie csrf = csrfCookie();

        MvcResult result = mvc.perform(post("/api/auth/resend-otp")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType("application/json")
                        .content("""
                                {"email":"customer@natfu.test"}
                                """))
                .andExpect(status().isOk()).andReturn();
        verify(authService).resendOtp(any(ResendOtpRequest.class));
        assertNull(result.getResponse().getCookie("access_token"));
        assertNull(result.getResponse().getCookie("refresh_token"));
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void resendWithoutCsrfIsRejectedBeforeCallingService() throws Exception {
        mvc.perform(post("/api/auth/resend-otp").contentType("application/json")
                        .content("""
                                {"email":"customer@natfu.test"}
                                """))
                .andExpect(status().isForbidden());
        verifyNoInteractions(context.getBean(AuthService.class));
    }

    private String signedToken(String secret, String type, Long id, Long version,
                               String email, Instant expiry) {
        var builder = Jwts.builder()
                .id("security-test-token")
                .subject(email)
                .claim("uid", id)
                .claim("role", "CUSTOMER")
                .claim("sessionVersion", version)
                .claim("tokenType", type)
                .issuedAt(Date.from(Instant.now().minusSeconds(120)));
        if (expiry != null) {
            builder.expiration(Date.from(expiry));
        }
        return builder.signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)),
                Jwts.SIG.HS256).compact();
    }

    private JwtService serviceWith(String accessSecret, String refreshSecret,
                                   long accessMs, long refreshMs) {
        var service = new JwtService();
        ReflectionTestUtils.setField(service, "accessSecret", accessSecret);
        ReflectionTestUtils.setField(service, "refreshSecret", refreshSecret);
        ReflectionTestUtils.setField(service, "accessTokenExpirationMs", accessMs);
        ReflectionTestUtils.setField(service, "refreshTokenExpirationMs", refreshMs);
        return service;
    }

    @Test
    void generatedTokensContainExpectedClaimsAndLifetimes() {
        Claims access = jwt.extractClaims(accessToken(), true);
        Claims refresh = jwt.extractClaims(refreshToken(), false);

        assertAll(
                () -> assertEquals(4L, access.get("uid", Long.class)),
                () -> assertEquals(account.getEmail(), access.getSubject()),
                () -> assertEquals("CUSTOMER", access.get("role", String.class)),
                () -> assertEquals(6L, access.get("sessionVersion", Long.class)),
                () -> assertEquals("ACCESS", access.get("tokenType", String.class)),
                () -> assertEquals("REFRESH", refresh.get("tokenType", String.class)),
                () -> assertNotNull(access.getId()),
                () -> assertNotNull(access.getIssuedAt()),
                () -> assertEquals(900000L,
                        access.getExpiration().getTime() - access.getIssuedAt().getTime()),
                () -> assertEquals(604800000L,
                        refresh.getExpiration().getTime() - refresh.getIssuedAt().getTime())
        );
        assertTrue(refreshToken().length() <= 1024);
        assertNotNull(refresh.getExpiration().toInstant());
    }

    @Test
    void eachGeneratedTokenHasADifferentId() {
        String first = refreshToken();
        String second = refreshToken();
        assertNotEquals(first, second);
        assertNotEquals(jwt.extractClaims(first, false).getId(),
                jwt.extractClaims(second, false).getId());
    }

    @Test
    void accessAndRefreshTokensCannotBeInterchanged() {
        assertThrows(JwtException.class, () -> jwt.extractClaims(refreshToken(), true));
        assertThrows(JwtException.class, () -> jwt.extractClaims(accessToken(), false));
    }

    @Test
    void wrongTypeIsRejectedEvenWhenSignedWithTheExpectedKey() {
        String token = signedToken(ACCESS_SECRET, "REFRESH", 4L, 6L,
                account.getEmail(), Instant.now().plusSeconds(300));
        assertThrows(JwtException.class, () -> jwt.extractClaims(token, true));
    }

    @Test
    void expiredAndForgedTokensAreRejected() {
        String expired = signedToken(ACCESS_SECRET, "ACCESS", 4L, 6L,
                account.getEmail(), Instant.now().minusSeconds(60));
        String forged = signedToken(REFRESH_SECRET, "ACCESS", 4L, 6L,
                account.getEmail(), Instant.now().plusSeconds(300));
        assertThrows(JwtException.class, () -> jwt.extractClaims(expired, true));
        assertThrows(JwtException.class, () -> jwt.extractClaims(forged, true));
    }

    @Test
    void tokenWithoutExpiryIsRejected() {
        String token = signedToken(ACCESS_SECRET, "ACCESS", 4L, 6L,
                account.getEmail(), null);
        assertThrows(JwtException.class, () -> jwt.extractClaims(token, true));
    }

    @Test
    void algorithmOtherThanHs256IsRejected() {
        String token = Jwts.builder()
                .subject(account.getEmail())
                .claim("tokenType", "ACCESS")
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(Keys.hmacShaKeyFor(ACCESS_SECRET.getBytes(StandardCharsets.UTF_8)),
                        Jwts.SIG.HS384)
                .compact();
        assertThrows(JwtException.class, () -> jwt.extractClaims(token, true));
    }

    @Test
    void invalidSecretAndLifetimeConfigurationsFailEarly() {
        assertThrows(RuntimeException.class,
                () -> serviceWith("short", REFRESH_SECRET, 900000, 604800000)
                        .validateConfiguration());
        assertThrows(IllegalStateException.class,
                () -> serviceWith(ACCESS_SECRET, ACCESS_SECRET, 900000, 604800000)
                        .validateConfiguration());
        assertThrows(IllegalStateException.class,
                () -> serviceWith(ACCESS_SECRET, REFRESH_SECRET, 0, 604800000)
                        .validateConfiguration());
        assertThrows(IllegalStateException.class,
                () -> serviceWith(ACCESS_SECRET, REFRESH_SECRET, 900000, 900000)
                        .validateConfiguration());
    }

    @Test
    void readsTheRequestedCookieAndHandlesNoCookies() {
        var request = new MockHttpServletRequest();
        assertNull(jwt.getTokenFromCookie(request, "access_token"));
        request.setCookies(new Cookie("other", "ignored"), new Cookie("access_token", "value"));
        assertEquals("value", jwt.getTokenFromCookie(request, "access_token"));
        assertNull(jwt.getTokenFromCookie(request, "refresh_token"));
    }

    @Test
    void validAccessCookieAuthenticatesWithoutCreatingHttpSession() throws Exception {
        MvcResult result = mvc.perform(get("/api/private/me").cookie(accessCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(4))
                .andExpect(jsonPath("$.role").value("CUSTOMER")).andReturn();
        assertNull(result.getRequest().getSession(false));
    }

    @Test
    void missingBlankOrMalformedAccessCookieGets401Json() throws Exception {
        mvc.perform(get("/api/private/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        for (String value : List.of("", "broken.token.value")) {
            mvc.perform(get("/api/private/me").cookie(new Cookie("access_token", value)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void securityFailuresUseTheSharedErrorResponseAndWriteWarnings() throws Exception {
        var logger = (ch.qos.logback.classic.Logger)
                org.slf4j.LoggerFactory.getLogger(SecurityConfig.class);
        var appender = new ch.qos.logback.core.read.ListAppender<
                ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);

        try {
            assertErrorResponse(mvc.perform(get("/api/private/me"))
                    .andExpect(status().isUnauthorized()).andReturn(),
                    401, "Unauthorized", "/api/private/me");

            Cookie token = accessCookie();
            assertErrorResponse(mvc.perform(get("/api/private/admin").cookie(token))
                    .andExpect(status().isForbidden()).andReturn(),
                    403, "Forbidden", "/api/private/admin");

            assertErrorResponse(mvc.perform(post("/api/private/change").cookie(token))
                    .andExpect(status().isForbidden()).andReturn(),
                    403, "Forbidden", "/api/private/change");

            assertEquals(3, appender.list.size());
            for (var event : appender.list) {
                assertEquals(ch.qos.logback.classic.Level.WARN, event.getLevel());
                assertFalse(event.getFormattedMessage().contains("/api/private/"));
                assertFalse(event.getFormattedMessage().contains(token.getValue()));
            }
            assertTrue(appender.list.get(0).getFormattedMessage().contains("reason=SESSION_REQUIRED"));
            assertTrue(appender.list.get(1).getFormattedMessage().contains("reason=ACCESS_DENIED"));
            assertTrue(appender.list.get(2).getFormattedMessage().contains("reason=CSRF_REJECTED"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private void assertErrorResponse(MvcResult result, int status,
                                     String reason, String path) throws Exception {
        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ObjectMapper mapper = context.getBean(ObjectMapper.class);
        ErrorResponse response = mapper.readValue(json, ErrorResponse.class);

        assertNotNull(response.timestamp());
        assertEquals(status, response.status());
        assertEquals(reason, response.error());
        assertFalse(response.message().isBlank());
        assertEquals(path, response.path());
        assertNull(response.validationErrors());
        assertTrue(mapper.readTree(json).has("validationErrors"));
    }

    @Test
    void bearerAndRefreshCookieAloneDoNotAuthenticate() throws Exception {
        mvc.perform(get("/api/private/me").header("Authorization", "Bearer " + accessToken()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/private/me").cookie(new Cookie("refresh_token", refreshToken())))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/private/me").cookie(new Cookie("access_token", refreshToken())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void oldSessionVersionGets401() throws Exception {
        Cookie oldCookie = accessCookie();
        account.setSessionVersion(7L);
        mvc.perform(get("/api/private/me").cookie(oldCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void disabledAndUnverifiedAccountsGet401() throws Exception {
        Cookie token = accessCookie();
        account.setIsActive(false);
        mvc.perform(get("/api/private/me").cookie(token)).andExpect(status().isUnauthorized());
        account.setIsActive(true);
        account.setIsEmailVerified(false);
        mvc.perform(get("/api/private/me").cookie(token)).andExpect(status().isUnauthorized());
    }

    @Test
    void deletedAccountAndChangedEmailGet401() throws Exception {
        Cookie token = accessCookie();
        account.setEmail("changed@natfu.test");
        mvc.perform(get("/api/private/me").cookie(token)).andExpect(status().isUnauthorized());
        when(repository.findById(4L)).thenReturn(Optional.empty());
        mvc.perform(get("/api/private/me").cookie(token)).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidIdentityAndSessionClaimsGet401() throws Exception {
        for (Long id : new Long[]{null, 0L, -1L}) {
            String token = signedToken(ACCESS_SECRET, "ACCESS", id, 6L,
                    account.getEmail(), Instant.now().plusSeconds(300));
            mvc.perform(get("/api/private/me").cookie(new Cookie("access_token", token)))
                    .andExpect(status().isUnauthorized());
        }
        for (Long version : new Long[]{null, -1L}) {
            String token = signedToken(ACCESS_SECRET, "ACCESS", 4L, version,
                    account.getEmail(), Instant.now().plusSeconds(300));
            mvc.perform(get("/api/private/me").cookie(new Cookie("access_token", token)))
                    .andExpect(status().isUnauthorized());
        }
        for (String email : new String[]{null, ""}) {
            String token = signedToken(ACCESS_SECRET, "ACCESS", 4L, 6L,
                    email, Instant.now().plusSeconds(300));
            mvc.perform(get("/api/private/me").cookie(new Cookie("access_token", token)))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void currentDatabaseRoleControlsAccessRatherThanTokenRole() throws Exception {
        Cookie token = accessCookie();
        mvc.perform(get("/api/private/admin").cookie(token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        account.setRole(RoleEnum.ADMIN);
        mvc.perform(get("/api/private/admin").cookie(token)).andExpect(status().isOk());
        Cookie adminCookie = accessCookie();
        account.setRole(RoleEnum.CUSTOMER);
        mvc.perform(get("/api/private/admin").cookie(adminCookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfIsRequiredAndValidatedForWrites() throws Exception {
        mvc.perform(post("/api/private/change").cookie(accessCookie()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("CSRF token thiếu hoặc không hợp lệ"));
        Cookie csrf = csrfCookie();
        assertNotNull(csrf);
        assertFalse(csrf.isHttpOnly());
        assertEquals("/", csrf.getPath());

        mvc.perform(post("/api/private/change").cookie(accessCookie(), csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/private/change").cookie(accessCookie(), csrf)
                        .header("X-XSRF-TOKEN", "incorrect"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/private/change").cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicAuthenticationRoutesStillRequireCsrf() throws Exception {
        mvc.perform(post("/api/auth/login")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/refresh")).andExpect(status().isForbidden());
        Cookie csrf = csrfCookie();
        String refresh = refreshToken();
        when(context.getBean(AuthService.class).refreshAccessToken(refresh)).thenReturn(accessToken());
        mvc.perform(post("/api/auth/refresh").cookie(csrf,
                        new Cookie("access_token", "expired-token"), new Cookie("refresh_token", refresh))
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("access_token"));
        verify(repository, never()).findById(anyLong());
    }

    @Test
    void publicCsrfBootstrapWorksWithoutAuthentication() throws Exception {
        mvc.perform(get("/api/auth/csrf").cookie(new Cookie("access_token", "expired-token")))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void corsAllowsOnlyConfiguredOriginsWithCredentials() throws Exception {
        for (String origin : List.of("http://localhost:5173", "http://127.0.0.1:5173")) {
            mvc.perform(options("/api/private/change")
                            .header("Origin", origin)
                            .header("Access-Control-Request-Method", "POST")
                            .header("Access-Control-Request-Headers", "Content-Type,X-XSRF-TOKEN"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin))
                    .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        }
        mvc.perform(options("/api/private/change")
                        .header("Origin", "https://unapproved.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticationManagerUsesBcryptAndChecksAccountStatus() {
        AuthenticationManager manager = context.getBean(AuthenticationManager.class);
        Authentication authentication = manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(
                        " CUSTOMER4@NATFU.TEST ", "Natfu@123"));
        assertTrue(authentication.isAuthenticated());
        assertNull(authentication.getCredentials());
        verify(repository).findByEmailIgnoreCase("CUSTOMER4@NATFU.TEST");

        assertThrows(AuthenticationException.class, () -> manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(account.getEmail(), "wrong")));
        account.setIsEmailVerified(false);
        assertThrows(AuthenticationException.class, () -> manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(account.getEmail(), "Natfu@123")));
        account.setIsEmailVerified(true);
        account.setIsActive(false);
        assertThrows(AuthenticationException.class, () -> manager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(account.getEmail(), "Natfu@123")));
    }

    @Test
    void userDetailsServiceRejectsBlankOrMissingAccounts() {
        var service = context.getBean(CustomerUserDetailsService.class);
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername(null));
        assertThrows(UsernameNotFoundException.class, () -> service.loadUserByUsername("  "));
        when(repository.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        assertThrows(UsernameNotFoundException.class,
                () -> service.loadUserByUsername("missing@natfu.test"));
    }

    @Test
    void principalJsonDoesNotExposeAccountOrPasswordHash() {
        ObjectMapper mapper = context.getBean(ObjectMapper.class);
        String json = mapper.writeValueAsString(new CustomerUserDetails(account));
        assertFalse(json.contains("accountId"));
        assertFalse(json.contains("password"));
        assertFalse(json.contains(account.getPasswordHash()));
        assertTrue(json.contains(account.getEmail()));
    }

    @Test
    void downstreamApplicationErrorsAreNotReclassifiedAsTokenErrors() {
        Exception exception = assertThrows(Exception.class,
                () -> mvc.perform(get("/api/private/fail").cookie(accessCookie())));
        assertInstanceOf(IllegalArgumentException.class, exception.getCause());
    }

    @Test
    void csrfCookieConfigurationUsesSecureAndSameSite() {
        var config = new SecurityConfig();
        ReflectionTestUtils.setField(config, "cookieSecure", true);
        ReflectionTestUtils.setField(config, "cookieSameSite", "None");
        var repository = config.csrfTokenRepository();
        var request = new MockHttpServletRequest();
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        repository.saveToken(repository.generateToken(request), request, response);
        Cookie cookie = response.getCookie("XSRF-TOKEN");
        assertNotNull(cookie);
        assertTrue(cookie.getSecure());
        assertEquals("None", cookie.getAttribute("SameSite"));
        ReflectionTestUtils.setField(config, "cookieSecure", false);
        assertThrows(IllegalStateException.class, config::csrfTokenRepository);
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CustomerUserDetailsService.class, AuthController.class,
            nhom03.natfuticket.service.impl.CookieServiceImpl.class})
    static class TestConfiguration {

        @Bean
        AccountRepository accountRepository() {
            return mock(AccountRepository.class);
        }

        @Bean
        AuthService authService() {
            return mock(AuthService.class);
        }

        @Bean
        ObjectMapper objectMapper() {
            return JsonMapper.builder().build();
        }

        @Bean
        TestEndpoints testEndpoints() {
            return new TestEndpoints();
        }
    }

    // Các endpoint này chỉ tồn tại trong test, không tạo API nghiệp vụ trong src/main.
    @org.springframework.boot.test.context.TestComponent
    @RestController
    static class TestEndpoints {

        @PostMapping("/api/private/change")
        Map<String, Boolean> change() {
            return Map.of("ok", true);
        }

        @GetMapping("/api/private/me")
        Map<String, Object> me(Authentication authentication) {
            Account account = ((CustomerUserDetails) authentication.getPrincipal()).getAccount();
            return Map.of("accountId", account.getAccountId(), "role", account.getRole().name());
        }

        @PreAuthorize("hasRole('ADMIN')")
        @GetMapping("/api/private/admin")
        public Map<String, Boolean> admin() {
            return Map.of("ok", true);
        }

        @GetMapping("/api/private/fail")
        void fail() {
            throw new IllegalArgumentException("Application failure");
        }
    }
}
