package nhom03.natfuticket.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.enums.OtpPurposeEnum;
import nhom03.natfuticket.dto.response.LoginResponse;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.service.impl.AuthServiceImpl;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.*;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.time.Duration;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

// Chỉ chạy khi bật rõ ràng; luôn dùng cụm PostgreSQL test riêng trên loopback.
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
    void meProjectionFetchesProfileAndAvatarInOneStatement() {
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
                    "jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev", "natfu_verify", "");
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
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
        OtpService otpService() { return mock(OtpService.class); }

        @Bean
        EmailService emailService() { return mock(EmailService.class); }

        @Bean
        org.springframework.data.redis.core.StringRedisTemplate redisTemplate() {
            return mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        }
    }
}
