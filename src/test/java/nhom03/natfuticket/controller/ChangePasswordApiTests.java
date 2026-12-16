package nhom03.natfuticket.controller;

import jakarta.servlet.http.Cookie;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.RefreshToken;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.AuthService;
import nhom03.natfuticket.service.CookieService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte",
        "spring.datasource.username=natfu_verify", "spring.datasource.password=",
        "spring.mail.username=test@example.invalid", "spring.mail.password=test-only",
        "spring.data.redis.url=redis://127.0.0.1:1", "spring.jpa.show-sql=false",
        "app.jwt.secret.access=change-password-test-access-key-at-least-32-bytes",
        "app.jwt.secret.refresh=change-password-test-refresh-key-at-least-32-bytes"
})
@AutoConfigureMockMvc
class ChangePasswordApiTests {
    private static final String CURRENT = "CurrentPassword123";
    private static final String NEXT = "NewPassword123";
    @Autowired private MockMvc mvc;
    @Autowired private AccountRepository accounts;
    @Autowired private UserRepository users;
    @Autowired private RefreshTokenRepository tokens;
    @Autowired private JwtService jwt;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuthService auth;
    private Account account;
    private String accessToken;

    @BeforeEach
    void setup() {
        account = new Account();
        account.setEmail(UUID.randomUUID() + "@example.invalid");
        account.setPasswordHash(encoder.encode(CURRENT));
        account.setIsEmailVerified(true);
        account.setSessionVersion(7L);
        accounts.saveAndFlush(account);
        User user = new User();
        user.setAccount(account);
        user.setFullName("Password change test");
        users.saveAndFlush(user);
        RefreshToken token = new RefreshToken();
        token.setAccount(account);
        token.setRefreshToken("test-refresh-" + UUID.randomUUID());
        token.setExpiryDate(Instant.now().plusSeconds(3600));
        tokens.saveAndFlush(token);
        accessToken = accessToken();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM refresh_tokens WHERE account_id = ?", account.getAccountId());
        jdbc.update("DELETE FROM users WHERE account_id = ?", account.getAccountId());
        jdbc.update("DELETE FROM accounts WHERE account_id = ?", account.getAccountId());
    }

    @Test
    void requiresAuthenticationAndCsrf() throws Exception {
        // Kiểm tra: bắt buộc đăng nhập và CSRF.
        mvc.perform(post("/api/auth/change-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(CURRENT, NEXT, NEXT))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/change-password").cookie(cookie()).contentType(MediaType.APPLICATION_JSON)
                        .content(json(CURRENT, NEXT, NEXT))).andExpect(status().isForbidden());
        assertUnchanged();
    }

    @Test
    void wrongCurrentWinsOverBadNewAndConfirmationAndKeepsCookies() throws Exception {
        // Kiểm tra: ưu tiên báo sai mật khẩu hiện tại và giữ cookie.
        var response = mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("WrongPassword123", "1", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Mật khẩu hiện tại không chính xác."))
                .andExpect(jsonPath("$.validationErrors").isEmpty()).andReturn().getResponse();
        assertTrue(response.getHeaders("Set-Cookie").isEmpty());
        assertUnchanged();
    }

    @Test
    void validationErrorsFollowCurrentThenNewThenConfirmation() throws Exception {
        // Kiểm tra: kiểm tra thứ tự xác thực các trường mật khẩu.
        String[][] cases = {{"", "1", "", "currentPassword"},
                {CURRENT, "1", "", "newPassword"}, {CURRENT, NEXT, "", "confirmPassword"}};
        for (String[] data : cases) {
            mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(json(data[0], data[1], data[2])))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.validationErrors.length()").value(1))
                    .andExpect(jsonPath("$.validationErrors." + data[3]).exists());
        }
        assertUnchanged();
    }

    @Test
    void newPasswordEqualityAndUtf8LengthAreCheckedBeforeConfirmation() throws Exception {
        // Kiểm tra: kiểm tra mật khẩu mới trùng cũ và giới hạn UTF-8.
        mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json(CURRENT, CURRENT, "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Mật khẩu mới phải khác mật khẩu hiện tại."));
        mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json(CURRENT, "Aa1" + "á".repeat(35), "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Mật khẩu mới quá dài. Vui lòng chọn mật khẩu ngắn hơn."));
        assertUnchanged();
    }

    @Test
    void allRolesCanChangePasswordAndOldTokensCannotBeReused() throws Exception {
        // Kiểm tra: cho phép các vai trò đổi mật khẩu và thu hồi token cũ.
        for (RoleEnum role : RoleEnum.values()) {
            account = accounts.findById(account.getAccountId()).orElseThrow();
            account.setRole(role);
            accounts.saveAndFlush(account);
            accessToken = accessToken();
            String current = role == RoleEnum.values()[0] ? CURRENT : NEXT;
            String next = current.equals(CURRENT) ? NEXT : CURRENT;
            var response = mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(json(current, next, next)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Đổi mật khẩu thành công. Vui lòng đăng nhập lại."))
                    .andReturn().getResponse();
            assertTrue(response.getHeaders("Set-Cookie").stream()
                    .anyMatch(value -> value.startsWith("access_token=") && value.contains("Max-Age=0") && value.contains("Path=/;") && value.contains("HttpOnly")));
            assertTrue(response.getHeaders("Set-Cookie").stream()
                    .anyMatch(value -> value.startsWith("refresh_token=") && value.contains("Max-Age=0") && value.contains("Path=/api/auth")));
            assertTrue(encoder.matches(next, accounts.findById(account.getAccountId()).orElseThrow().getPasswordHash()));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=?", Integer.class, account.getAccountId()));
            mvc.perform(get("/api/auth/me").cookie(cookie())).andExpect(status().isUnauthorized());

            account = accounts.findById(account.getAccountId()).orElseThrow();
            account.setPasswordHash(encoder.encode(NEXT));
            accounts.saveAndFlush(account);
        }
    }

    @Test
    void successRejectsOldPasswordAndAcceptsNewPasswordOnLogin() throws Exception {
        // Kiểm tra: đăng nhập được bằng mật khẩu mới và từ chối mật khẩu cũ.
        mvc.perform(post("/api/auth/change-password").cookie(cookie()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json(CURRENT, NEXT, NEXT)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + account.getEmail() + "\",\"password\":\"" + CURRENT + "\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + account.getEmail() + "\",\"password\":\"" + NEXT + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void failedDatabaseUpdateRollsBackPasswordVersionTokensAndDoesNotClearCookies() {
        // Kiểm tra: rollback mật khẩu và phiên khi cập nhật DB thất bại.
        jdbc.execute("ALTER TABLE accounts ADD CONSTRAINT test_reject_password_change CHECK (account_id <> "
                + account.getAccountId() + " OR session_version = 7) NOT VALID");
        CookieService cookies = mock(CookieService.class);
        AuthController controller = new AuthController(auth, cookies, jwt, mock(CsrfTokenRepository.class));
        CustomerUserDetails principal = new CustomerUserDetails(account);
        var authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        try {
            assertThrows(RuntimeException.class, () -> controller.changePassword(authentication,
                    new ChangePasswordRequest(CURRENT, NEXT, NEXT),
                    new org.springframework.mock.web.MockHttpServletRequest(), new MockHttpServletResponse()));
            assertUnchanged();
            verifyNoInteractions(cookies);
        } finally {
            jdbc.execute("ALTER TABLE accounts DROP CONSTRAINT test_reject_password_change");
        }
    }

    private String accessToken() {
        return jwt.generateAccessToken(account.getAccountId(), account.getEmail(), account.getRole(), account.getSessionVersion());
    }

    private Cookie cookie() { return new Cookie("access_token", accessToken); }

    private String json(String current, String next, String confirm) {
        return "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\",\"confirmPassword\":\"" + confirm + "\"}";
    }

    private void assertUnchanged() {
        Account saved = accounts.findById(account.getAccountId()).orElseThrow();
        assertTrue(encoder.matches(CURRENT, saved.getPasswordHash()));
        assertEquals(7L, saved.getSessionVersion());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=?", Integer.class, account.getAccountId()));
    }
}
