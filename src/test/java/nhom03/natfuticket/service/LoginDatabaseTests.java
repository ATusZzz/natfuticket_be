package nhom03.natfuticket.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.enums.OtpPurposeEnum;
import nhom03.natfuticket.dto.response.LoginResponse;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.ManagedBeanSettings;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.hibernate.SpringBeanContainer;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.time.Duration;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;


@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LoginDatabaseTests {
    private AnnotationConfigApplicationContext context;
    private AuthService auth;
    private JwtService jwt;
    private JdbcTemplate jdbc;

    @BeforeAll
    void start() {
        context = new AnnotationConfigApplicationContext();
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.secret.access=database-test-access-key-only-at-least-32-bytes",
                "app.jwt.secret.refresh=database-test-refresh-key-only-at-least-32-bytes",
                "app.jwt.access-token-expiration-ms=900000",
                "app.jwt.refresh-token-expiration-ms=604800000");
        context.register(DatabaseConfiguration.class, AuthServiceImpl.class, JwtService.class);
        context.refresh();
        auth = context.getBean(AuthService.class);
        jwt = context.getBean(JwtService.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
    }

    @Test
    void concurrentLoginsLeaveExactlyOneCurrentSessionAndOldLogoutCannotRevokeIt() throws Exception {
        // Kiểm tra: hai lần đăng nhập đồng thời chỉ giữ một phiên hiện tại.
        long before = version();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<LoginResponse> login = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return auth.login(new LoginRequest("customer4@natfu.test", "Natfu@123"));
            };
            Future<LoginResponse> first = executor.submit(login);
            Future<LoginResponse> second = executor.submit(login);
            start.countDown();
            LoginResponse a = first.get(20, TimeUnit.SECONDS);
            LoginResponse b = second.get(20, TimeUnit.SECONDS);
            long va = jwt.extractClaims(a.accessToken(), true).get("sessionVersion", Long.class);
            long vb = jwt.extractClaims(b.accessToken(), true).get("sessionVersion", Long.class);
            assertEquals(Set.of(before + 1, before + 2), Set.of(va, vb));
            LoginResponse current = va > vb ? a : b;
            LoginResponse old = va > vb ? b : a;
            assertEquals(before + 2, version());
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=4", Integer.class));
            assertEquals(current.refreshToken(), jdbc.queryForObject(
                    "SELECT refresh_token FROM refresh_tokens WHERE account_id=4", String.class));
            auth.logout(old.refreshToken());
            assertEquals(before + 2, version());
            auth.logout(current.refreshToken());
            assertEquals(before + 3, version());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=4", Integer.class));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentLoginAndLogoutKeepTheNewLoginSessionValid() throws Exception {
        // Kiểm tra: đăng xuất phiên cũ không vô hiệu hóa lần đăng nhập mới.
        String address = "login-logout-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            LoginResponse previous = auth.login(new LoginRequest(address, "Natfu@123"));
            Future<LoginResponse> login = executor.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return auth.login(new LoginRequest(address, "Natfu@123"));
            });
            Future<?> logout = executor.submit(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                auth.logout(previous.refreshToken());
                return null;
            });
            start.countDown();
            LoginResponse current = login.get(20, TimeUnit.SECONDS);
            logout.get(20, TimeUnit.SECONDS);
            assertEquals(jwt.extractClaims(current.accessToken(), true).get("sessionVersion", Long.class),
                    jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=?", Integer.class, id));
            assertEquals(current.refreshToken(), jdbc.queryForObject(
                    "SELECT refresh_token FROM refresh_tokens WHERE account_id=?", String.class, id));
        } finally {
            executor.shutdownNow();
            deleteTestAccount(id);
        }
    }

    @Test
    void concurrentPasswordChangesAllowOnlyOneUseOfTheOldPassword() throws Exception {
        // Kiểm tra: hai lần đổi mật khẩu đồng thời chỉ dùng mật khẩu cũ một lần.
        String address = "password-race-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = executor.submit(passwordChangeAttempt(id, "FirstPassword123", start));
            Future<Boolean> second = executor.submit(passwordChangeAttempt(id, "SecondPassword123", start));
            start.countDown();
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
            String hash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id);
            PasswordEncoder encoder = context.getBean(PasswordEncoder.class);
            assertTrue(encoder.matches("FirstPassword123", hash) || encoder.matches("SecondPassword123", hash));
            assertFalse(encoder.matches("Natfu@123", hash));
        } finally {
            executor.shutdownNow();
            deleteTestAccount(id);
        }
    }

    @Test
    void preloadedAccountMustNotReuseSessionVersionAfterAnotherLoginCommits() {
        // Kiểm tra: đọc lại phiên sau khi lần đăng nhập khác commit.
        String address = "preloaded-login-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        TransactionTemplate transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        try {
            transaction.execute(status -> {

                var cached = context.getBean(AccountRepository.class).findById(id).orElseThrow();
                assertEquals(0L, cached.getSessionVersion());
                Future<LoginResponse> other = executor.submit(() -> auth.login(new LoginRequest(address, "Natfu@123")));
                LoginResponse previous = assertDoesNotThrow(() -> other.get(20, TimeUnit.SECONDS));
                assertEquals(1L, jwt.extractClaims(previous.accessToken(), true).get("sessionVersion", Long.class));
                LoginResponse current = auth.login(new LoginRequest(address, "Natfu@123"));
                assertEquals(2L, jwt.extractClaims(current.accessToken(), true).get("sessionVersion", Long.class));
                return null;
            });
            assertEquals(2L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        } finally {
            executor.shutdownNow();
            deleteTestAccount(id);
        }
    }

    @Test
    void preloadedAccountMustRejectOldPasswordAfterAnotherPasswordChangeCommits() {
        // Kiểm tra: đọc lại mật khẩu sau khi lần đổi mật khẩu khác commit.
        String address = "preloaded-password-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        TransactionTemplate transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        try {
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> transaction.execute(status -> {
                context.getBean(AccountRepository.class).findById(id).orElseThrow();
                Future<?> other = executor.submit(() -> auth.changePassword(id,
                        new ChangePasswordRequest("Natfu@123", "FirstPassword123", "FirstPassword123")));
                assertDoesNotThrow(() -> other.get(20, TimeUnit.SECONDS));
                return auth.changePassword(id,
                        new ChangePasswordRequest("Natfu@123", "SecondPassword123", "SecondPassword123"));
            }));
            assertEquals("Mật khẩu hiện tại không chính xác.", error.getMessage());
            String hash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id);
            assertTrue(context.getBean(PasswordEncoder.class).matches("FirstPassword123", hash));
            assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        } finally {
            executor.shutdownNow();
            deleteTestAccount(id);
        }
    }

    private Callable<Boolean> passwordChangeAttempt(long accountId, String password, CountDownLatch start) {
        return () -> {
            assertTrue(start.await(5, TimeUnit.SECONDS));
            try {
                auth.changePassword(accountId, new ChangePasswordRequest("Natfu@123", password, password));
                return true;
            } catch (IllegalArgumentException ex) {
                assertEquals("Mật khẩu hiện tại không chính xác.", ex.getMessage());
                return false;
            }
        };
    }

    private void deleteTestAccount(long accountId) {
        jdbc.update("DELETE FROM refresh_tokens WHERE account_id=?", accountId);
        jdbc.update("DELETE FROM users WHERE account_id=?", accountId);
        jdbc.update("DELETE FROM accounts WHERE account_id=?", accountId);
    }

    @Test
    void meProjectionFetchesProfileAndAvatarInOneStatement() {
        // Kiểm tra: lấy hồ sơ và avatar trong một truy vấn phiên đăng nhập.
        var statistics = context.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        var me = auth.me(5L);
        assertEquals(5L, me.accountId());
        assertEquals("https://res.cloudinary.com/demo/image/upload/woman.jpg", me.avatarUrl());
        assertEquals(1, statistics.getPrepareStatementCount());
        assertNull(auth.me(4L).avatarUrl());
    }

    @Test
    void refreshInsertFailureRollsBackVersionAndPreviousTokenDeletion() {
        // Kiểm tra: rollback phiên và token khi lưu refresh token lỗi.
        long before = version();
        var previousTokens = jdbc.queryForList(
                "SELECT refresh_token FROM refresh_tokens WHERE account_id=4 ORDER BY id", String.class);
        jdbc.execute("ALTER TABLE refresh_tokens ADD CONSTRAINT test_reject_refresh CHECK (false) NOT VALID");
        try {
            assertThrows(RuntimeException.class,
                    () -> auth.login(new LoginRequest("customer4@natfu.test", "Natfu@123")));
            assertEquals(before, version());
            assertEquals(previousTokens, jdbc.queryForList(
                    "SELECT refresh_token FROM refresh_tokens WHERE account_id=4 ORDER BY id", String.class));
        } finally {
            jdbc.execute("ALTER TABLE refresh_tokens DROP CONSTRAINT test_reject_refresh");
        }
    }

    @Test
    void passwordResetCommitsNewHashAndRevokesPreviousSession() {
        // Kiểm tra: đặt lại mật khẩu và thu hồi phiên cũ trong cùng transaction.
        String address = "reset-success-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        LoginResponse previous = auth.login(new LoginRequest(address, "Natfu@123"));
        allowPasswordReset();
        auth.forgotPassword(new ForgotPasswordRequest(address));
        verify(context.getBean(EmailService.class)).sendPasswordResetOtp(eq(address), eq("012345"));
        assertTrue(context.getBean(PasswordEncoder.class).matches("Natfu@123",
                jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id)));
        assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=?", Integer.class, id));
        auth.resetPassword(new ResetPasswordRequest(address, "012345", "NewPassword123", "NewPassword123"));
        String hash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id);
        PasswordEncoder encoder = context.getBean(PasswordEncoder.class);
        assertTrue(encoder.matches("NewPassword123", hash));
        assertFalse(encoder.matches("Natfu@123", hash));
        assertEquals(2L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE account_id=?", Integer.class, id));
        assertEquals(1L, jwt.extractClaims(previous.accessToken(), true).get("sessionVersion", Long.class));
        LoginResponse next = auth.login(new LoginRequest(address, "NewPassword123"));
        assertEquals(3L, jwt.extractClaims(next.accessToken(), true).get("sessionVersion", Long.class));
    }

    @Test
    void otpMailFailurePreservesRealPasswordVersionAndPreviousSession() {
        // Kiểm tra: giữ mật khẩu và phiên khi gửi OTP lỗi.
        String address = "reset-fail-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        LoginResponse previous = auth.login(new LoginRequest(address, "Natfu@123"));
        String previousHash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id);
        allowPasswordReset();
        doThrow(new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Test SMTP failure"))
                .when(context.getBean(EmailService.class)).sendPasswordResetOtp(eq(address), anyString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> auth.forgotPassword(new ForgotPasswordRequest(address)));
        assertEquals(previousHash, jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id));
        assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        assertEquals(previous.refreshToken(), jdbc.queryForObject(
                "SELECT refresh_token FROM refresh_tokens WHERE account_id=?", String.class, id));
    }

    @Test
    void simultaneousPasswordResetsCannotConsumeTheSameOtpTwice() throws Exception {
        // Kiểm tra: hai yêu cầu đặt lại mật khẩu cùng OTP chỉ đổi mật khẩu một lần.
        String address = "reset-race-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        var available = new java.util.concurrent.atomic.AtomicBoolean(true);
        OtpService otp = context.getBean(OtpService.class);
        when(otp.verifyOtp(address, "012345", OtpPurposeEnum.RESET_PASSWORD)).thenAnswer(i -> {
            if (!available.get()) throw new IllegalArgumentException("OTP đã dùng");
            return true;
        });
        doAnswer(i -> { available.set(false); return null; }).when(otp).deleteOtp(address, OtpPurposeEnum.RESET_PASSWORD);
        try (var pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Boolean> reset = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try { auth.resetPassword(new ResetPasswordRequest(address,"012345","NewPassword123","NewPassword123")); return true; }
                catch (IllegalArgumentException e) { return false; }
            };
            var first = pool.submit(reset); var second = pool.submit(reset); start.countDown();
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
        verify(otp, times(1)).deleteOtp(address, OtpPurposeEnum.RESET_PASSWORD);
    }

    @Test
    void simultaneousVerificationConsumesOtpOnceAndKeepsOneUser() throws Exception {
        // Kiểm tra: hai yêu cầu xác thực cùng tài khoản không sử dụng lại OTP đã xóa.
        String address = "verify-race-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        jdbc.update("UPDATE accounts SET is_email_verified=false WHERE account_id=?", id);
        var available = new java.util.concurrent.atomic.AtomicBoolean(true);
        OtpService otp = context.getBean(OtpService.class);
        when(otp.verifyOtp(address, "012345")).thenAnswer(i -> {
            if (!available.get()) throw new IllegalArgumentException("OTP đã dùng");
            return true;
        });
        doAnswer(i -> { available.set(false); return null; }).when(otp).deleteOtp(address);
        try (var pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Boolean> verify = () -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try { auth.verifyOtp(new nhom03.natfuticket.dto.request.VerifyOtpRequest(address,"012345")); return true; }
                catch (IllegalArgumentException e) { return false; }
            };
            var first = pool.submit(verify); var second = pool.submit(verify); start.countDown();
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        assertTrue(jdbc.queryForObject("SELECT is_email_verified FROM accounts WHERE account_id=?", Boolean.class, id));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users WHERE account_id=?", Integer.class, id));
        verify(otp, times(1)).deleteOtp(address);
    }

    private long createResetAccount(String address) {
        String hash = context.getBean(PasswordEncoder.class).encode("Natfu@123");
        long id = jdbc.queryForObject("""
                INSERT INTO accounts (email, password_hash, role, is_email_verified)
                VALUES (?, ?, 'CUSTOMER', true) RETURNING account_id
                """, Long.class, address, hash);
        jdbc.update("INSERT INTO users (account_id, full_name) VALUES (?, ?)", id, "Password reset test");
        return id;
    }

    private void allowPasswordReset() {
        OtpService otp = context.getBean(OtpService.class);
        when(otp.generateOtp()).thenReturn("012345");
        when(otp.verifyOtp(anyString(), eq("012345"), eq(OtpPurposeEnum.RESET_PASSWORD))).thenReturn(true);
    }

    @Test
    void databaseFailureDuringResetPreservesPasswordVersionTokensAndOtp() {
        // Kiểm tra: giữ mật khẩu, phiên, token và OTP khi DB lỗi.
        String address = "reset-db-fail-" + UUID.randomUUID() + "@natfu.test";
        long id = createResetAccount(address);
        LoginResponse previous = auth.login(new LoginRequest(address, "Natfu@123"));
        allowPasswordReset();
        String hash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id);
        jdbc.execute("ALTER TABLE accounts ADD CONSTRAINT test_reject_reset CHECK (session_version < 2) NOT VALID");
        try {
            assertThrows(RuntimeException.class, () -> auth.resetPassword(
                    new ResetPasswordRequest(address, "012345", "NewPassword123", "NewPassword123")));
            assertEquals(hash, jdbc.queryForObject("SELECT password_hash FROM accounts WHERE account_id=?", String.class, id));
            assertEquals(1L, jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=?", Long.class, id));
            assertEquals(previous.refreshToken(), jdbc.queryForObject(
                    "SELECT refresh_token FROM refresh_tokens WHERE account_id=?", String.class, id));
            verify(context.getBean(OtpService.class), never()).deleteOtp(address, OtpPurposeEnum.RESET_PASSWORD);
        } finally {
            jdbc.execute("ALTER TABLE accounts DROP CONSTRAINT test_reject_reset");
        }
    }

    private long version() {
        return jdbc.queryForObject("SELECT session_version FROM accounts WHERE account_id=4", Long.class);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = AccountRepository.class)
    static class DatabaseConfiguration {
        @Bean
        DataSource dataSource() {
            return new DriverManagerDataSource(
                    "jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte", "natfu_verify", "");
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(
                DataSource dataSource, ConfigurableListableBeanFactory beanFactory) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setPackagesToScan("nhom03.natfuticket.entity");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            Properties properties = new Properties();
            properties.setProperty("hibernate.hbm2ddl.auto", "validate");
            properties.setProperty("hibernate.generate_statistics", "true");
            properties.setProperty("hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl");
            factory.setJpaProperties(properties);
            // Let Spring inject entity listener dependencies as it does in the application.
            factory.getJpaPropertyMap().put(ManagedBeanSettings.BEAN_CONTAINER, new SpringBeanContainer(beanFactory));
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        @Primary
        EntityManager entityManager(EntityManagerFactory factory) {
            return SharedEntityManagerCreator.createSharedEntityManager(factory);
        }

        @Bean
        PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

        @Bean
        org.springframework.validation.beanvalidation.LocalValidatorFactoryBean serviceValidator() {
            return new org.springframework.validation.beanvalidation.LocalValidatorFactoryBean();
        }

        @Bean
        OtpService otpService() { return mock(OtpService.class); }

        @Bean
        EmailService emailService() { return mock(EmailService.class); }

        @Bean
        org.springframework.data.redis.core.StringRedisTemplate redisTemplate() {
            return mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        }
    }
}
