package nhom03.natfuticket.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.http.Cookie;

import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.security.JwtService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;


// Explicit opt-in; never uses the team's DB or a developer's .env.
@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:postgresql://127.0.0.1:${natfu.test.pgport:55439}/natfu_ticket_dev_nwte",
            "spring.datasource.username=natfu_verify",
            "spring.datasource.password=",
            "spring.mail.username=test@example.invalid",
            "spring.mail.password=test-only",
            "spring.data.redis.url=redis://127.0.0.1:1",
            "spring.config.import=",
            "cloudinary.cloud-name=test-only",
            "cloudinary.api-key=test-only",
            "cloudinary.api-secret=test-only",
            "app.jwt.secret.access=admin-tests-only-access-key-at-least-32-bytes",
            "app.jwt.secret.refresh=admin-tests-only-refresh-key-at-least-32-bytes",
            "spring.jpa.show-sql=false"
        })
@AutoConfigureMockMvc
@Transactional
class AdminApiTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper mapper;
    @Autowired nhom03.natfuticket.service.AdminUserService userService;
    @Autowired nhom03.natfuticket.service.AdminEventService eventService;
    private long adminId, customerId, userId;
    private String suffix, customerEmail;
    private Cookie adminCookie, customerCookie;

    @BeforeEach
    void fixture() {
        suffix = UUID.randomUUID().toString();
        adminId = account("admin-" + suffix + "@test.invalid", "ADMIN");
        customerEmail = "customer-" + suffix + "@test.invalid";
        customerId = account(customerEmail, "CUSTOMER");
        userId =
                jdbc.queryForObject(
                        "INSERT INTO users(account_id, full_name) VALUES (?, 'Admin Test Customer')"
                                + " RETURNING user_id",
                        Long.class,
                        customerId);
        adminCookie = token(adminId, "admin-" + suffix + "@test.invalid", RoleEnum.ADMIN);
        customerCookie = token(customerId, customerEmail, RoleEnum.CUSTOMER);
    }

    private long account(String email, String role) {
        return jdbc.queryForObject(
                "INSERT INTO accounts(email,password_hash,role,is_active,is_email_verified) VALUES"
                        + " (?,'test-only-hash',?,true,true) RETURNING account_id",
                Long.class,
                email,
                role);
    }

    private Cookie token(long id, String email, RoleEnum role) {
        return new Cookie("access_token", jwt.generateAccessToken(id, email, role, 0));
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request.cookie(adminCookie);
    }

    @Test
    void guestAndEveryNonAdminRoleAreDeniedWithErrorResponse() throws Exception {
        for (String path :
                new String[] {
                    "/api/admin/users",
                    "/api/admin/events",
                    "/api/admin/settings",
                    "/api/admin/banners",
                    "/api/admin/transactions",
                    "/api/admin/revenue",
                    "/api/admin/revenue/export",
                    "/api/admin/dashboard"
                }) {
            mvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.path").value(path));
            for (RoleEnum role :
                    new RoleEnum[] {RoleEnum.CUSTOMER, RoleEnum.ORGANIZER, RoleEnum.STAFF}) {
                jdbc.update(
                        "UPDATE accounts SET role=? WHERE account_id=?", role.name(), customerId);
                mvc.perform(get(path).cookie(token(customerId, customerEmail, role)))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.status").value(403));
            }
        }
    }

    @Test
    void csrfIsRequiredEvenForAdmin() throws Exception {
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/status", customerId))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false,\"reason\":\"test\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("CSRF token thiếu hoặc không hợp lệ"));
    }

    @Test
    void usersAreFilteredAndSecretsNeverAppear() throws Exception {
        mvc.perform(
                        admin(get("/api/admin/users"))
                                .param("q", customerEmail)
                                .param("role", "CUSTOMER")
                                .param("active", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].email").value(customerEmail))
                .andExpect(jsonPath("$.items[0].fullName").value("Admin Test Customer"))
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.items[0].refreshTokens").doesNotExist());
    }

    @Test
    void userFilterEscapesSqlWildcards() throws Exception {
        mvc.perform(admin(get("/api/admin/users")).param("q", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void invalidPagingAndPathUseExistingErrorShape() throws Exception {
        mvc.perform(admin(get("/api/admin/users")).param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.size").exists());
        mvc.perform(admin(get("/api/admin/users/not-a-number")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.path").value("/api/admin/users/not-a-number"));
        mvc.perform(admin(get("/api/admin/users/999999999")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Không tìm thấy tài khoản."));
    }

    @Test
    void lockingUserRevokesSessionsAndAuditsAtomically() throws Exception {
        jdbc.update(
                "INSERT INTO refresh_tokens(account_id,refresh_token,expiry_date) VALUES"
                        + " (?,?,'2099-01-01')",
                customerId,
                "test-token-" + suffix);
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/status", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false,\"reason\":\"Kiểm tra khóa\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertEquals(
                1L,
                jdbc.queryForObject(
                        "SELECT session_version FROM accounts WHERE account_id=?",
                        Long.class,
                        customerId));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "SELECT count(*) FROM refresh_tokens WHERE account_id=?",
                        Integer.class,
                        customerId));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM admin_audit_logs WHERE target_type='ACCOUNT' AND"
                                + " target_id=?",
                        Integer.class,
                        customerId));
        mvc.perform(get("/api/auth/me").cookie(customerCookie))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/status", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":true,\"reason\":\"Mở lại\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void roleChangePersistsAndInvalidatesOldToken() throws Exception {
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/role", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"role\":\"ORGANIZER\",\"reason\":\"Phân công tổ"
                                                + " chức\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ORGANIZER"));
        assertEquals(
                "ORGANIZER",
                jdbc.queryForObject(
                        "SELECT role FROM accounts WHERE account_id=?", String.class, customerId));
        mvc.perform(get("/api/auth/me").cookie(customerCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void selfLockAndSelfDemotionAreRejected() throws Exception {
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/status", adminId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false,\"reason\":\"test\"}"))
                .andExpect(status().isConflict());
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/role", adminId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"CUSTOMER\",\"reason\":\"test\"}"))
                .andExpect(status().isConflict());
        assertEquals(
                "ADMIN",
                jdbc.queryForObject(
                        "SELECT role FROM accounts WHERE account_id=?", String.class, adminId));
    }

    @Test
    void unverifiedAccountCannotBecomeAdmin() throws Exception {
        jdbc.update("UPDATE accounts SET is_email_verified=false WHERE account_id=?", customerId);
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/role", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"ADMIN\",\"reason\":\"test\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void malformedJsonAndMissingReasonAreBadRequests() throws Exception {
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/role", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"role\":\"ROOT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));
        mvc.perform(
                        admin(patch("/api/admin/users/{id}/status", customerId))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false,\"reason\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.reason").exists());
    }

    private long event() {
        return jdbc.queryForObject(
                "INSERT INTO events(organizer_id,category_id,title,slug,status) VALUES (?,(SELECT"
                        + " min(category_id) FROM categories),? ,?,'PENDING_REVIEW') RETURNING"
                        + " event_id",
                Long.class,
                userId,
                "Review " + suffix,
                "review-" + suffix);
    }

    @Test
    void eventProfileShowsOtherEventsAndReviewer() throws Exception {
        long id = event();
        jdbc.update("UPDATE users SET phone='0900000000' WHERE user_id=?", userId);
        jdbc.update("INSERT INTO users(account_id, full_name) VALUES (?, 'Reviewer')", adminId);
        jdbc.update("INSERT INTO events(organizer_id, category_id, title, slug, status) "
                + "SELECT organizer_id, category_id, title, slug || '-other', 'COMPLETED' "
                + "FROM events WHERE event_id=?", id);
        mvc.perform(admin(patch("/api/admin/events/{id}/review", id))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"REJECTED\",\"reason\":\"Missing details\"}"))
                .andExpect(status().isOk());
        mvc.perform(admin(get("/api/admin/events/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizer.phone").value("0900000000"))
                .andExpect(jsonPath("$.organizer.completed").value(1))
                .andExpect(jsonPath("$.organizer.rejected").value(0))
                .andExpect(jsonPath("$.history[0].actorName").value("Reviewer"));
    }

    @Test
    void approvePendingEventAuditsAndPreservesPublicVisibilityRules() throws Exception {
        long id = event();
        mvc.perform(get("/api/events/review-" + suffix)).andExpect(status().isNotFound());
        mvc.perform(admin(get("/api/admin/events/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.event.status").value("PENDING_REVIEW"));
        mvc.perform(
                        admin(patch("/api/admin/events/{id}/review", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"decision\":\"PUBLISHED\",\"reason\":\"Đủ hồ sơ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
        mvc.perform(get("/api/events/review-" + suffix)).andExpect(status().isOk());
        assertEquals(
                "Đủ hồ sơ",
                jdbc.queryForObject(
                        "SELECT reason FROM admin_audit_logs WHERE target_type='EVENT' AND"
                                + " target_id=?",
                        String.class,
                        id));
        mvc.perform(
                        admin(patch("/api/admin/events/{id}/review", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"decision\":\"REJECTED\",\"reason\":\"Lặp thao tác\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectionRetainsReasonAndStaysPrivate() throws Exception {
        long id = event();
        mvc.perform(
                        admin(patch("/api/admin/events/{id}/review", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"decision\":\"REJECTED\",\"reason\":\"Thiếu giấy tờ\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mvc.perform(get("/api/events/review-" + suffix)).andExpect(status().isNotFound());
        mvc.perform(admin(get("/api/admin/events/{id}", id)))
                .andExpect(jsonPath("$.history[0].reason").value("Thiếu giấy tờ"));
    }

    @Test
    void heroUsesEventCoverAndHidesCancelledOrExpiredSelections() throws Exception {
        jdbc.update("UPDATE shows SET status='CANCELLED' WHERE start_time > now()");
        long id = event();
        String image = "https://example.test/cover.jpg";
        jdbc.update("UPDATE events SET status='PUBLISHED', thumbnail_url=? WHERE event_id=?", image, id);
        String addShow = """
                INSERT INTO shows (event_id, venue_id, show_name, start_time, end_time, status)
                VALUES (?, (SELECT min(venue_id) FROM venues), 'Show', now()+interval '1 day',
                        now()+interval '2 days', 'SCHEDULED')
                """;
        jdbc.update(addShow, id);
        jdbc.update(addShow, id);
        mvc.perform(get("/api/banners").param("source", "events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].imageUrl").value(image))
                .andExpect(jsonPath("$[0].targetUrl").value("/chi-tiet-su-kien?slug=review-" + suffix));
        mvc.perform(admin(get("/api/admin/banners/selection")))
                .andExpect(jsonPath("$.length()").value(0));
        String selection = "/api/admin/banners/selection";
        String body = "{\"eventId\":" + id + "}";
        mvc.perform(get("/api/admin/banners/events").cookie(customerCookie)).andExpect(status().isForbidden());
        mvc.perform(admin(get("/api/admin/banners/events")).param("q", suffix))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].imageUrl").value(image));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(admin(post(selection)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNoContent());
        }
        String selected = mvc.perform(admin(get(selection))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].visible").value(true))
                .andReturn().getResponse().getContentAsString();
        long bannerId = mapper.readTree(selected).get(0).get("id").asLong();
        mvc.perform(get("/api/banners").param("source", "events")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrl").value(image))
                .andExpect(jsonPath("$[0].targetUrl").value("/chi-tiet-su-kien?heroEvent=" + id + "&slug=review-" + suffix));
        jdbc.update("UPDATE shows SET status='CANCELLED' WHERE event_id=?", id);
        mvc.perform(get("/api/banners").param("source", "events")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(admin(post(selection)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.status").value(409));
        mvc.perform(admin(delete(selection + "/" + bannerId)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(admin(get(selection))).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void heroRejectsOverCapacityAndStaleOrdering() throws Exception {
        long id = event();
        jdbc.update("UPDATE events SET status='PUBLISHED',thumbnail_url='https://example.test/test.png' WHERE event_id=?", id);
        jdbc.update("""
                INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time,status)
                SELECT ?, min(venue_id), 'Show', now()+interval '1 day', now()+interval '2 days', 'SCHEDULED'
                FROM venues
                """, id);
        jdbc.update("""
                INSERT INTO banners(title,image_url,target_url,enabled,sort_order)
                SELECT 'Selected', 'https://example.test/test.png',
                       '/chi-tiet-su-kien?heroEvent=' || (100000 + n) || '&slug=test', true, n
                FROM generate_series(1,20) n
                """);
        mvc.perform(admin(post("/api/admin/banners/selection")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"eventId\":" + id + "}"))
                .andExpect(status().isConflict());
        var previous = jdbc.queryForList("SELECT banner_id FROM banners WHERE enabled ORDER BY sort_order,banner_id", Long.class);
        var order = previous.reversed();
        String body = mapper.writeValueAsString(java.util.Map.of("previous", previous, "order", order));
        mvc.perform(admin(put("/api/admin/banners/selection/order")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isNoContent());
        mvc.perform(admin(get("/api/admin/banners/selection")))
                .andExpect(jsonPath("$[0].id").value(order.getFirst().intValue()));
        mvc.perform(admin(put("/api/admin/banners/selection/order")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
    }

    private String banner(long version, String image, String starts, String ends) {
        return "{\"title\":\"Test banner\",\"imageUrl\":\""
                + image
                + "\",\"targetUrl\":\"/tim-kiem-su-kien\",\"enabled\":true,\"sortOrder\":1,\"reason\":\"Test\",\"version\":"
                + (version < 0 ? "null" : version)
                + ",\"startsAt\":"
                + starts
                + ",\"endsAt\":"
                + ends
                + "}";
    }

    @Test
    void bannerCrudAndVersionConflictsAreEnforced() throws Exception {
        var created =
                mvc.perform(
                                admin(post("/api/admin/banners"))
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                banner(
                                                        -1,
                                                        "https://example.invalid/image.png",
                                                        "null",
                                                        "null")))
                        .andExpect(status().isCreated())
                        .andReturn();
        var body = mapper.readTree(created.getResponse().getContentAsString());
        long id = body.get("id").asLong(), version = body.get("version").asLong();
        mvc.perform(get("/api/banners"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Test banner"));
        mvc.perform(
                        admin(put("/api/admin/banners/{id}", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        banner(
                                                version,
                                                "https://example.invalid/new.png",
                                                "null",
                                                "null")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(version + 1));
        mvc.perform(
                        admin(put("/api/admin/banners/{id}", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        banner(
                                                version,
                                                "https://example.invalid/stale.png",
                                                "null",
                                                "null")))
                .andExpect(status().isConflict());
        mvc.perform(
                        admin(delete("/api/admin/banners/{id}", id))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"version\":"
                                                + (version + 1)
                                                + ",\"reason\":\"Kết thúc chiến dịch\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/banners")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void publicBannersRespectScheduleAndRejectUnsafeUrls() throws Exception {
        mvc.perform(
                        admin(post("/api/admin/banners"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        banner(
                                                -1,
                                                "https://example.invalid/future.png",
                                                "\"2099-01-01T00:00:00Z\"",
                                                "null")))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/banners")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(
                        admin(post("/api/admin/banners"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(banner(-1, "javascript:alert(1)", "null", "null")))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        admin(post("/api/admin/banners"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        banner(
                                                -1,
                                                "https://example.invalid/x.png",
                                                "\"2030-01-02T00:00:00Z\"",
                                                "\"2030-01-01T00:00:00Z\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bannerRejectsLocalImageUrls() throws Exception {
        for (String localUrl : new String[]{"/uploads/cover.png", "/api/banners/images/cover.png"}) {
            mvc.perform(admin(post("/api/admin/banners")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(banner(-1, localUrl, "null", "null")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void settingsPersistAndStaleUpdateIsRejected() throws Exception {
        var response =
                mvc.perform(admin(get("/api/admin/settings")))
                        .andExpect(status().isOk())
                        .andReturn();
        var body = mapper.readTree(response.getResponse().getContentAsString());
        long version = body.get("version").asLong();
        String request =
                "{\"version\":"
                        + version
                        + ",\"ticketHoldMinutes\":20,\"maxTicketsPerOrder\":8,\"platformFeePercent\":4.5,\"enableRefunds\":true,\"refundDeadlineHours\":48,\"platformName\":\"Admin"
                        + " test\",\"supportEmail\":\"help@test.invalid\",\"supportPhone\":\"19001234\",\"maintenanceMode\":false,\"reason\":\"Điều"
                        + " chỉnh tham số\"}";
        mvc.perform(
                        admin(put("/api/admin/settings"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(version + 1));
        mvc.perform(get("/api/platform-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticketHoldMinutes").value(20));
        mvc.perform(
                        admin(put("/api/admin/settings"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(request))
                .andExpect(status().isConflict());
    }

    @Test
    void reportsRejectInvalidOrUnboundedPeriods() throws Exception {
        for (String[] range :
                new String[][] {
                    {"2099-02-30", "2099-03-01"},
                    {"2099-02-02", "2099-02-01"},
                    {"2097-01-01", "2099-01-01"}
                }) {
            mvc.perform(
                            admin(get("/api/admin/revenue"))
                                    .param("from", range[0])
                                    .param("to", range[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    private static final String PAYOUTS = "/api/admin/payouts";

    private long payoutEvent() {
        long id = event();
        jdbc.update("UPDATE events SET status='PUBLISHED' WHERE event_id=?", id);
        long show = reportShow(id);
        jdbc.update(
                "UPDATE shows SET start_time=now()-interval '5 days', end_time=now()-interval '4"
                    + " days' WHERE show_id=?",
                show);
        long order = booking("CONFIRMED");
        jdbc.update(
                "UPDATE bookings SET"
                    + " platform_fee_percent=5,platform_fee_amount=5000,total_amount=105000 WHERE"
                    + " booking_id=?",
                order);
        addTicket(order, show, 500);
        addTicket(order, show, 500);
        payment(order, "SUCCESS", 105000, "2025-10-10T00:00:00Z");
        jdbc.update(
                "INSERT INTO"
                    + " event_payment_infos(event_id,bank_name,account_holder_name,account_number)"
                    + " VALUES (?,'TEST','TEST BTC','00123456789')",
                id);
        return id;
    }

    private tools.jackson.databind.JsonNode payoutPost(String path, Object body) throws Exception {
        return mapper.readTree(
                mvc.perform(
                                admin(post(PAYOUTS + path))
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsBytes(body)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
    }

    private tools.jackson.databind.JsonNode payoutPreview(long event) throws Exception {
        return mapper.readTree(
                mvc.perform(admin(get(PAYOUTS + "/events/" + event)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
    }

    private tools.jackson.databind.JsonNode createPayout(long event) throws Exception {
        return payoutPost(
                "",
                java.util.Map.of(
                        "eventId", event, "preview", payoutPreview(event).get("preview").asText()));
    }

    @Test
    void payoutWorkflowUsesOriginalFeesAndRecordsExactlyOneTransfer() throws Exception {
        long event = payoutEvent();
        mvc.perform(admin(get(PAYOUTS).param("status", "READY").param("q", suffix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.items[0].netAmount").value(100000))
                .andExpect(jsonPath("$.results.items[0].accountNumber").doesNotExist());
        var created = createPayout(event);
        assertEquals(1000, created.get("ticketsSold").asInt());
        assertTrue(created.get("accountNumber") == null || created.get("accountNumber").isNull());
        String path = "/" + created.at("/item/payoutId").asLong();
        var started =
                payoutPost(path + "/start", java.util.Map.of("revision", created.get("revision")));
        assertEquals("00123456789", started.get("accountNumber").asText());
        var payload = new java.util.HashMap<String, Object>();
        payload.put("revision", started.get("revision"));
        payload.put("actualAmount", 99999);
        payload.put("bankTransactionCode", "TEST-" + suffix);
        payload.put("transferredAt", java.time.Instant.now().toString());
        payload.put("verified", true);
        mvc.perform(
                        admin(post(PAYOUTS + path + "/confirm"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(payload)))
                .andExpect(status().isConflict());
        payload.put("actualAmount", 100000);
        assertEquals(
                "COMPLETED", payoutPost(path + "/confirm", payload).at("/item/status").asText());
        assertEquals(3, payoutPost(path + "/confirm", payload).get("history").size());
        mvc.perform(admin(get(PAYOUTS + "/export").param("q", suffix)))
                .andExpect(status().isOk())
                .andExpect(
                        content().string(org.hamcrest.Matchers.containsString("NATFUP" + event)));
    }

    @Test
    void payoutBlocksChangedRecipientAndDuplicateStart() throws Exception {
        long id = payoutEvent();
        var p = createPayout(id);
        String path = "/" + p.at("/item/payoutId").asLong();
        var start = java.util.Map.of("revision", p.get("revision"));
        var active = payoutPost(path + "/start", start);
        mvc.perform(
                        admin(post(PAYOUTS + path + "/start"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(start)))
                .andExpect(status().isConflict());
        jdbc.update(
                "UPDATE event_payment_infos SET account_number='00002222' WHERE event_id=?", id);
        assertFalse(payoutPreview(id).at("/item/blockedReason").isNull());
        var reset =
                payoutPost(
                        path + "/reset",
                        java.util.Map.of(
                                "revision",
                                active.get("revision"),
                                "verified",
                                true,
                                "reason",
                                "Chưa chuyển tiền"));
        var rejected =
                payoutPost(
                        path + "/reject",
                        java.util.Map.of(
                                "revision", reset.get("revision"), "reason", "Chờ xác minh"));
        var reopened =
                payoutPost(
                        path + "/reopen",
                        java.util.Map.of(
                                "revision",
                                rejected.get("revision"),
                                "preview",
                                rejected.get("preview"),
                                "reason",
                                "Đã kiểm tra"));
        assertEquals("PENDING", reopened.at("/item/status").asText());
    }

    @Test
    void payoutRejectsMissingBankAndUnauthorizedRequests() throws Exception {
        long id = payoutEvent();
        jdbc.update("DELETE FROM event_payment_infos WHERE event_id=?", id);
        assertEquals("BLOCKED", payoutPreview(id).at("/item/status").asText());
        mvc.perform(get(PAYOUTS).cookie(customerCookie)).andExpect(status().isForbidden());
        mvc.perform(admin(post(PAYOUTS)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        admin(post(PAYOUTS))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void payoutPreviewExpiresWhenBankChangesAndDuplicatePaymentsAreBlocked() throws Exception {
        long id = payoutEvent();
        var preview = payoutPreview(id).get("preview");
        jdbc.update(
                "UPDATE event_payment_infos SET account_number='0123456789' WHERE event_id=?", id);
        mvc.perform(
                        admin(post(PAYOUTS))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsBytes(
                                                java.util.Map.of(
                                                        "eventId", id, "preview", preview))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").exists());
        long booking =
                jdbc.queryForObject(
                        "SELECT booking_id FROM bookings WHERE user_id=?", Long.class, userId);
        payment(booking, "SUCCESS", 105000, "2025-10-11T00:00:00Z");
        assertEquals("BLOCKED", payoutPreview(id).at("/item/status").asText());
        mvc.perform(
                        admin(
                                get(PAYOUTS)
                                        .param("status", "CANDIDATE")
                                        .param("q", suffix)
                                        .param("from", "2020-01-01")
                                        .param("to", "2099-12-31")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.blocked").value(1));
    }

    @Test
    void payoutExcludesRefundedOrdersAndRejectsReusedBankReference() throws Exception {
        long id = payoutEvent();
        long show =
                jdbc.queryForObject("SELECT show_id FROM shows WHERE event_id=?", Long.class, id);
        long refunded = booking("REFUNDED");
        addTicket(refunded, show, 1000);
        payment(refunded, "SUCCESS", 100000, "2025-10-10T00:00:00Z");
        var created = createPayout(id);
        assertEquals(100000, created.get("refunded").asInt());
        assertEquals(100000, created.at("/item/netAmount").asInt());
        String path = "/" + created.at("/item/payoutId").asLong();
        var started =
                payoutPost(path + "/start", java.util.Map.of("revision", created.get("revision")));
        String reference = "TX-" + suffix;
        jdbc.update(
                """
INSERT INTO payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status,bank_transaction_code,transferred_at)
SELECT event_id,?,100,0,100,'COMPLETED',?,now() FROM events e
WHERE e.event_id<>? AND NOT EXISTS (SELECT 1 FROM payouts p WHERE p.event_id=e.event_id)
ORDER BY event_id LIMIT 1
""",
                reference,
                reference,
                id);
        var input =
                java.util.Map.of(
                        "revision",
                        started.get("revision"),
                        "bankTransactionCode",
                        reference,
                        "actualAmount",
                        100000,
                        "transferredAt",
                        java.time.Instant.now().toString(),
                        "verified",
                        true);
        mvc.perform(
                        admin(post(PAYOUTS + path + "/confirm"))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsBytes(input)))
                .andExpect(status().isConflict());
        assertEquals("PROCESSING", payoutPreview(id).at("/item/status").asText());
    }

    @Test
    void payoutWaitsForLastShowAndBlocksOutstandingRefunds() throws Exception {
        long id = payoutEvent();
        long last = reportShow(id);
        mvc.perform(admin(get(PAYOUTS + "/events/" + id))).andExpect(status().isNotFound());
        jdbc.update(
                "UPDATE shows SET start_time=now()-interval '1 day', end_time=now()-interval '1"
                    + " hour' WHERE show_id=?",
                last);
        assertEquals("BLOCKED", payoutPreview(id).at("/item/status").asText());
        jdbc.update("UPDATE shows SET status='CANCELLED' WHERE show_id=?", last);
        assertEquals("READY", payoutPreview(id).at("/item/status").asText());
        jdbc.update(
                """
INSERT INTO payment_receipts(provider,provider_transaction_id,amount,paid_at,status,raw_payload,received_at,booking_id)
SELECT 'TEST',?,105000,now(),'REFUND_REQUIRED','{}',now(),booking_id FROM bookings WHERE user_id=?
""",
                suffix,
                userId);
        assertEquals("BLOCKED", payoutPreview(id).at("/item/status").asText());
    }

    @Autowired nhom03.natfuticket.service.AdminPayoutService payoutService;

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void payoutOnlyOneAdminCanStartTransfer() throws Exception {
        long second = account("payout-" + suffix + "@test.invalid", "ADMIN");
        long id = payoutEvent();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var gate = new java.util.concurrent.CountDownLatch(1);
        try {
            var p = createPayout(id);
            long pid = p.at("/item/payoutId").asLong();
            var cmd =
                    new nhom03.natfuticket.dto.request.AdminPayoutRequest.Decision(
                            p.get("revision").asLong(), null, null, null);
            var first =
                    executor.submit(
                            concurrent(
                                    gate, () -> payoutService.decide(pid, "start", cmd, adminId)));
            var other =
                    executor.submit(
                            concurrent(
                                    gate, () -> payoutService.decide(pid, "start", cmd, second)));
            gate.countDown();
            int a = first.get(20, java.util.concurrent.TimeUnit.SECONDS);
            int b = other.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(java.util.Set.of(200, 409), java.util.Set.of(a, b));
            assertEquals(a == 200, payoutPreview(id).get("canProcess").asBoolean());
        } finally {
            executor.shutdownNow();
            jdbc.update("DELETE FROM payouts WHERE event_id=?", id);
            jdbc.update("DELETE FROM event_payment_infos WHERE event_id=?", id);
            jdbc.update(
                    "DELETE FROM payments WHERE booking_id IN (SELECT booking_id FROM bookings"
                        + " WHERE user_id=?)",
                    userId);
            jdbc.update(
                    "DELETE FROM booking_details WHERE booking_id IN (SELECT booking_id FROM"
                        + " bookings WHERE user_id=?)",
                    userId);
            jdbc.update("DELETE FROM bookings WHERE user_id=?", userId);
            jdbc.update(
                    "DELETE FROM ticket_types WHERE show_id IN (SELECT show_id FROM shows WHERE"
                        + " event_id=?)",
                    id);
            jdbc.update("DELETE FROM shows WHERE event_id=?", id);
            cleanCommittedFixtures(second, id);
        }
    }

    private long booking(String status) {
        return jdbc.queryForObject(
                "INSERT INTO"
                    + " bookings(user_id,booking_code,contact_name,contact_email,contact_phone,expires_at,status,subtotal,total_amount)"
                    + " VALUES (?,?, 'Test',?,'0901234567','2099-02-01',?,100000,100000) RETURNING"
                    + " booking_id",
                Long.class,
                userId,
                "BK-" + UUID.randomUUID(),
                customerEmail,
                status);
    }

    private long payment(long booking, String status, int amount, String time) {
        return jdbc.queryForObject(
                "INSERT INTO"
                    + " payments(booking_id,transaction_code,payment_method,amount,status,payment_time)"
                    + " VALUES (?,?,'VNPAY',?,?,CAST(? AS timestamptz)) RETURNING payment_id",
                Long.class,
                booking,
                "TX-" + UUID.randomUUID(),
                amount,
                status,
                time);
    }

    private long reportShow(long eventId) {
        return jdbc.queryForObject(
                """
INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time,status)
VALUES (?,(SELECT min(venue_id) FROM venues),'Show',now(),now()+interval '1 day','SCHEDULED')
RETURNING show_id
""",
                Long.class,
                eventId);
    }

    private void addTicket(long booking, long show, int quantity) {
        long ticket =
                jdbc.queryForObject(
                        """
INSERT INTO ticket_types(show_id,name,price,total_quantity,sale_start_at,sale_end_at)
VALUES (?,?,100,100,now(),now()+interval '1 day') RETURNING ticket_type_id
""",
                        Long.class,
                        show,
                        "Test " + UUID.randomUUID());
        jdbc.update(
                """
                INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal)
                VALUES (?,?,?,100,?)
                """,
                booking,
                ticket,
                quantity,
                100 * quantity);
    }

    @Test
    void revenueFiltersDemoAndCountsFeesOncePerOrder() throws Exception {
        long eventId = event();
        long show = reportShow(eventId);
        long demo = booking("CONFIRMED"), live = booking("CONFIRMED");
        addTicket(demo, show, 2);
        addTicket(demo, show, 1);
        addTicket(live, show, 4);
        long paymentId = payment(demo, "SUCCESS", 300, "2003-04-01T10:00:00Z");
        jdbc.update("UPDATE payments SET transaction_code=? WHERE payment_id=?", "DEMO-" + suffix, paymentId);
        jdbc.update("UPDATE bookings SET platform_fee_amount=15 WHERE booking_id=?", demo);
        jdbc.update("""
                INSERT INTO payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status,created_at)
                VALUES (?,?,300,15,285,'PENDING','2003-04-01T12:00:00Z')
                """, eventId, "PO-" + suffix);
        mvc.perform(admin(get("/api/admin/revenue")).param("source", "demo")
                        .param("from", "2003-04-01").param("to", "2003-04-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordedPlatformFees").value(15))
                .andExpect(jsonPath("$.settlements.length()").value(1));
        payment(live, "SUCCESS", 400, "2003-04-01T10:00:00Z");
        for (String source : java.util.List.of("demo", "live", "all")) {
            int count = source.equals("demo") ? 3 : source.equals("live") ? 4 : 7;
            mvc.perform(admin(get("/api/admin/revenue")).param("source", source)
                            .param("from", "2003-04-01").param("to", "2003-04-01"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.recordedPlatformFees").value(source.equals("all") ? 15 : 0))
                    .andExpect(jsonPath("$.settlements.length()").value(source.equals("all") ? 1 : 0))
                    .andExpect(jsonPath("$.ticketsSold").value(count))
                    .andExpect(jsonPath("$.netSales").value(count * 100))
                    .andExpect(jsonPath("$.eventReconciliations[0].totalTickets").value(300))
                    .andExpect(jsonPath("$.eventReconciliations[0].mixedSources").value(!source.equals("all")));
        }
        mvc.perform(admin(get("/api/admin/revenue")).param("source", "demo")
                        .param("from", "2003-04-01").param("to", "2003-04-01"))
                .andExpect(jsonPath("$.estimatedPlatformFees").value(15));
        for (String type : java.util.List.of("summary_by_event", "transaction_details")) {
            String csv = mvc.perform(admin(get("/api/admin/revenue/export")).param("source", "demo")
                            .param("from", "2003-04-01").param("to", "2003-04-01").param("type", type))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertEquals(2, csv.lines().count());
            assertTrue(csv.contains("300.00"));
            assertFalse(csv.contains("400.00"));
        }
        mvc.perform(admin(get("/api/admin/revenue")).param("source", "invalid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void revenueCountsPaymentsOnceAndUsesVietnamDayBoundary() throws Exception {
        long paid = booking("CONFIRMED"), refunded = booking("REFUNDED");
        payment(paid, "SUCCESS", 100000, "2001-01-01T17:00:00Z");
        payment(refunded, "SUCCESS", 200000, "2001-01-02T16:59:59Z");
        payment(paid, "FAILED", 999999, "2001-01-02T10:00:00Z");
        payment(paid, "SUCCESS", 500, "2001-01-01T16:59:59Z");
        payment(paid, "SUCCESS", 700, "2001-01-02T17:00:00Z");
        long show = reportShow(event());
        addTicket(paid, show, 2);
        addTicket(paid, show, 3);
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("from", "2001-01-02")
                                .param("to", "2001-01-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grossAmount").value(300000))
                .andExpect(jsonPath("$.refundedBookingAmount").value(200000))
                .andExpect(jsonPath("$.netSales").value(100000))
                .andExpect(jsonPath("$.successfulPayments").value(2))
                .andExpect(jsonPath("$.ticketsSold").value(5))
                .andExpect(jsonPath("$.daily[0].day").value("2001-01-02"))
                .andExpect(jsonPath("$.daily[0].platformRevenue").value(0))
                .andExpect(jsonPath("$.pendingPayout").value(100000))
                .andExpect(jsonPath("$.comparison.previousFrom").value("2001-01-01"))
                .andExpect(jsonPath("$.comparison.netSalesChangePercent").value(19900))
                .andExpect(jsonPath("$.eventReconciliations[0].ticketsSold").value(5))
                .andExpect(jsonPath("$.eventReconciliations[0].netGmv").value(100000));
    }

    @Test
    void revenueRollsUpIndependentDatesAndReconcilesEachBookingOnce() throws Exception {
        long id = event();
        jdbc.update("UPDATE events SET status='COMPLETED', title='Hòa nhạc' WHERE event_id=?", id);
        long show = reportShow(id);
        long paid = booking("CONFIRMED"), refunded = booking("REFUNDED");
        addTicket(paid, show, 2);
        addTicket(paid, show, 3);
        addTicket(refunded, show, 4);
        payment(paid, "SUCCESS", 100, "2000-12-31T03:00:00Z");
        payment(paid, "SUCCESS", 200, "2000-12-31T17:00:00Z");
        long other = payment(refunded, "SUCCESS", 100, "2001-01-01T11:00:00Z");
        jdbc.update("UPDATE payments SET payment_method='SEPAY' WHERE payment_id=?", other);
        payment(paid, "FAILED", 1234, "2001-01-01T11:00:00Z");
        payment(booking("CONFIRMED"), "SUCCESS", 200, "2000-12-29T11:00:00Z");
        long previousEvent =
                jdbc.queryForObject(
                        """
INSERT INTO events(organizer_id,category_id,title,slug,status)
VALUES (?,(SELECT min(category_id) FROM categories),'Previous',?,'COMPLETED')
RETURNING event_id
""",
                        Long.class,
                        userId,
                        "previous-" + suffix);
        jdbc.update(
                """
INSERT INTO payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status,created_at)
VALUES (?,?,300,30,270,'PROCESSING','2000-12-31T17:00:00Z'),
       (?,?,200,60,140,'PENDING','2000-12-30T10:00:00Z')
""",
                id,
                "PO-" + suffix,
                previousEvent,
                "OLD-" + suffix);

        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("startDate", "2000-12-31")
                                .param("endDate", "2001-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2000-12-31"))
                .andExpect(jsonPath("$.to").value("2001-01-01"))
                .andExpect(jsonPath("$.netSales").value(300))
                .andExpect(jsonPath("$.pendingPayout").value(270))
                .andExpect(jsonPath("$.comparison.previousFrom").value("2000-12-29"))
                .andExpect(jsonPath("$.comparison.previousTo").value("2000-12-30"))
                .andExpect(jsonPath("$.comparison.netSalesChangePercent").value(50))
                .andExpect(jsonPath("$.comparison.platformRevenueChangePercent").value(-50))
                .andExpect(jsonPath("$.paymentMethods.length()").value(2))
                .andExpect(jsonPath("$.paymentMethods[0].method").value("SEPAY"))
                .andExpect(jsonPath("$.paymentMethods[0].netSales").value(0))
                .andExpect(jsonPath("$.paymentMethods[0].transactionCount").value(1))
                .andExpect(jsonPath("$.paymentMethods[1].netSales").value(300))
                .andExpect(jsonPath("$.paymentMethods[1].transactionCount").value(2))
                .andExpect(jsonPath("$.daily[1].day").value("2001-01-01"))
                .andExpect(jsonPath("$.daily[1].platformRevenue").value(30))
                .andExpect(jsonPath("$.weekly.length()").value(2))
                .andExpect(jsonPath("$.weekly[0].to").value("2000-12-31"))
                .andExpect(jsonPath("$.weekly[1].from").value("2001-01-01"))
                .andExpect(jsonPath("$.weekly[1].to").value("2001-01-01"))
                .andExpect(jsonPath("$.weekly[1].netSales").value(200))
                .andExpect(jsonPath("$.monthly[1].platformRevenue").value(30))
                .andExpect(jsonPath("$.eventReconciliations.length()").value(1))
                .andExpect(jsonPath("$.eventReconciliations[0].eventId").value(id))
                .andExpect(jsonPath("$.eventReconciliations[0].eventName").value("Hòa nhạc"))
                .andExpect(
                        jsonPath("$.eventReconciliations[0].organizerName")
                                .value("Admin Test Customer"))
                .andExpect(jsonPath("$.eventReconciliations[0].ticketsSold").value(5))
                .andExpect(jsonPath("$.eventReconciliations[0].netGmv").value(300))
                .andExpect(jsonPath("$.eventReconciliations[0].platformRevenue").value(30))
                .andExpect(jsonPath("$.eventReconciliations[0].paidToOrganizer").value(0))
                .andExpect(jsonPath("$.eventReconciliations[0].pendingPayout").value(270))
                .andExpect(jsonPath("$.eventReconciliations[0].status").value("PENDING_PAYOUT"));

        jdbc.update(
                "UPDATE payouts SET status='COMPLETED',transferred_at='2001-01-01T10:00:00Z' WHERE"
                    + " event_id=?",
                id);
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("from", "2000-12-31")
                                .param("to", "2001-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingPayout").value(0))
                .andExpect(jsonPath("$.eventReconciliations[0].paidToOrganizer").value(270))
                .andExpect(jsonPath("$.eventReconciliations[0].status").value("SETTLED"));
    }

    @Test
    void revenueClipsFutureDatesAndHandlesEmptyComparison() throws Exception {
        var today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var end = today.plusDays(5);
        payment(booking("CONFIRMED"), "SUCCESS", 200, end + "T00:00:00Z");
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("startDate", today.toString())
                                .param("endDate", end.toString()))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.comparison.previousFrom").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.comparison.previousTo").value(today.minusDays(1).toString()))
                .andExpect(jsonPath("$.daily[?(@.day == '" + end + "')]").isEmpty());
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("from", end.toString())
                                .param("to", end.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.netSales").value(0))
                .andExpect(jsonPath("$.daily").isEmpty())
                .andExpect(jsonPath("$.paymentMethods").isEmpty())
                .andExpect(jsonPath("$.eventReconciliations").isEmpty());
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("from", "2001-01-01")
                                .param("to", "2001-01-01"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.comparison.netSalesChangePercent")
                                .value(org.hamcrest.Matchers.nullValue()))
                .andExpect(
                        jsonPath("$.comparison.platformRevenueChangePercent")
                                .value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void revenueExportsVietnameseCsvForTheSamePeriodWithoutPrivateData() throws Exception {
        long id = event();
        jdbc.update(
                "UPDATE events SET title=?,status='PUBLISHED' WHERE event_id=?",
                "=Test, \"Vé\"",
                id);
        long paid = booking("CONFIRMED");
        long show = reportShow(id);
        addTicket(paid, show, 2);
        addTicket(paid, show, 3);
        long tx = payment(paid, "SUCCESS", 125000, "2001-01-01T17:00:00Z");
        jdbc.update(
                "UPDATE payments SET gateway_response='private-payload' WHERE payment_id=?", tx);
        payment(paid, "FAILED", 600000, "2001-01-02T06:00:00Z");
        payment(paid, "SUCCESS", 700000, "2001-01-02T17:00:00Z");
        for (String type : new String[] {"summary_by_event", "transaction_details"}) {
            var response =
                    mvc.perform(
                                    admin(get("/api/admin/revenue/export"))
                                            .param("type", type)
                                            .param("startDate", "2001-01-02")
                                            .param("endDate", "2001-01-02"))
                            .andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith("text/csv"))
                            .andExpect(
                                    header().string(
                                                    "Content-Disposition",
                                                    org.hamcrest.Matchers.containsString(
                                                            type + ".csv")))
                            .andReturn()
                            .getResponse();
            String csv = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
            assertTrue(csv.startsWith("\uFEFF\"Mã "));
            assertEquals(2, csv.lines().count());
            assertTrue(csv.contains("125000.00"));
            assertFalse(csv.contains("private-payload"));
            assertFalse(csv.contains(customerEmail));
            if (type.equals("summary_by_event")) {
                assertTrue(csv.contains("\"'=Test, \"\"Vé\"\"\""));
                assertTrue(csv.contains("WAITING_EVENT_END"));
            } else {
                assertTrue(csv.contains("2001-01-02 00:00:00"));
                assertTrue(csv.contains("VNPAY"));
            }
        }
    }

    @Test
    void revenueRejectsConflictingDatesAndInvalidExportsWithErrorResponse() throws Exception {
        mvc.perform(admin(get("/api/admin/revenue/export")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.type").exists());
        mvc.perform(
                        admin(get("/api/admin/revenue/export"))
                                .param("type", "transaction_details")
                                .param("startDate", "2000-02-30")
                                .param("endDate", "2000-03-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        for (String path : new String[] {"/api/admin/revenue", "/api/admin/revenue/export"}) {
            mvc.perform(
                            admin(get(path))
                                    .param("from", "2001-01-01")
                                    .param("startDate", "2001-01-02")
                                    .param("endDate", "2001-01-03")
                                    .param("type", "summary_by_event"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.path").value(path))
                    .andExpect(jsonPath("$.status").value(400));
        }
        for (String type : new String[] {"invalid", ""}) {
            mvc.perform(admin(get("/api/admin/revenue/export")).param("type", type))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.validationErrors.type").exists());
        }
    }

    @Test
    void revenueUsesTransferDateAndKeepsNegativeEventBalanceAcrossLeapDay() throws Exception {
        long id = event();
        jdbc.update("UPDATE events SET status='COMPLETED' WHERE event_id=?", id);
        long order = booking("CONFIRMED");
        addTicket(order, reportShow(id), 1);
        payment(order, "SUCCESS", 40, "2000-02-28T14:00:00Z");
        payment(order, "SUCCESS", 60, "2000-02-29T14:00:00Z");
        jdbc.update(
                """
INSERT INTO payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status,created_at,transferred_at)
VALUES (?,?,200,20,180,'COMPLETED','2000-02-01T10:00:00Z','2000-02-29T12:00:00Z')
""",
                id,
                "PO-" + suffix);
        var request =
                admin(get("/api/admin/revenue"))
                        .param("from", "2000-02-28")
                        .param("to", "2000-02-29");
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weekly.length()").value(1))
                .andExpect(jsonPath("$.weekly[0].netSales").value(100))
                .andExpect(jsonPath("$.monthly[0].to").value("2000-02-29"))
                .andExpect(jsonPath("$.monthly[0].netSales").value(100))
                .andExpect(jsonPath("$.eventReconciliations[0].platformRevenue").value(0))
                .andExpect(jsonPath("$.eventReconciliations[0].paidToOrganizer").value(180))
                .andExpect(jsonPath("$.eventReconciliations[0].pendingPayout").value(-80))
                .andExpect(jsonPath("$.eventReconciliations[0].status").value("NEGATIVE_BALANCE"));
        jdbc.update("UPDATE events SET status='CANCELLED' WHERE event_id=?", id);
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventReconciliations[0].status").value("CANCELLED"));
    }

    @Test
    void transactionSearchAndDetailDoNotExposeGatewayPayload() throws Exception {
        long id = payment(booking("CONFIRMED"), "SUCCESS", 123000, "2099-01-02T00:00:00Z");
        jdbc.update(
                "UPDATE payments SET gateway_response='private-provider-payload' WHERE"
                        + " payment_id=?",
                id);
        mvc.perform(
                        admin(get("/api/admin/transactions"))
                                .param("from", "2099-01-02")
                                .param("to", "2099-01-02")
                                .param("status", "SUCCESS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(admin(get("/api/admin/transactions/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transaction.amount").value(123000))
                .andExpect(jsonPath("$.transaction.gatewayResponse").doesNotExist());
        mvc.perform(admin(get("/api/admin/transactions/999999999")))
                .andExpect(status().isNotFound());
    }

    @Test
    void dashboardUsesDatabaseCounts() throws Exception {
        long before =
                jdbc.queryForObject(
                        "SELECT count(*) FROM events WHERE status='PENDING_REVIEW'", Long.class);
        event();
        mvc.perform(admin(get("/api/admin/dashboard")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingEvents").value(before + 1))
                .andExpect(jsonPath("$.month.daily").isArray());
    }

    @Test
    void maintenanceBlocksPublicDataButKeepsAdminAndAuthenticationAvailable() throws Exception {
        jdbc.update("UPDATE system_settings SET maintenance_mode=true WHERE settings_id=1");
        mvc.perform(get("/api/events"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(
                        jsonPath("$.message")
                                .value("Hệ thống đang bảo trì. Vui lòng quay lại sau."));
        mvc.perform(get("/api/auth/csrf")).andExpect(status().isNoContent());
        mvc.perform(admin(get("/api/events"))).andExpect(status().isOk());
        mvc.perform(admin(get("/api/admin/settings"))).andExpect(status().isOk());
    }

    @Test
    void feesAndTransferredPayoutsUseTheirOwnRecordedDates() throws Exception {
        for (int i = 0; i < 4; i++) {
            long eventId =
                    jdbc.queryForObject(
                            "INSERT INTO events(organizer_id,category_id,title,slug,status) VALUES"
                                    + " (?,(SELECT min(category_id) FROM categories),'Settlement"
                                    + " test',?,'PUBLISHED') RETURNING event_id",
                            Long.class,
                            userId,
                            "settlement-" + UUID.randomUUID());
            String status = i == 1 ? "PROCESSING" : i == 2 ? "REJECTED" : "COMPLETED";
            jdbc.update(
                    "INSERT INTO"
                        + " payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status,created_at,transferred_at)"
                        + " VALUES (?,?,1000,?,?,?,CAST(? AS timestamptz),'2001-01-02T15:00:00Z')",
                    eventId,
                    "PO-" + UUID.randomUUID(),
                    (i + 1) * 10,
                    1000 - (i + 1) * 10,
                    status,
                    i == 3 ? "2000-12-01T00:00:00Z" : "2001-01-01T17:00:00Z");
        }
        mvc.perform(
                        admin(get("/api/admin/revenue"))
                                .param("from", "2001-01-02")
                                .param("to", "2001-01-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recordedPlatformFees").value(30))
                .andExpect(jsonPath("$.paidOutAmount").value(1950))
                .andExpect(jsonPath("$.pendingPayout").value(-1980))
                .andExpect(jsonPath("$.daily[0].grossAmount").value(0))
                .andExpect(jsonPath("$.daily[0].platformRevenue").value(30))
                .andExpect(jsonPath("$.weekly[0].platformRevenue").value(30))
                .andExpect(jsonPath("$.monthly[0].platformRevenue").value(30))
                .andExpect(jsonPath("$.settlements.length()").value(3))
                .andExpect(jsonPath("$.eventReconciliations.length()").value(3))
                .andExpect(jsonPath("$.eventReconciliations[0].platformRevenue").value(10))
                .andExpect(jsonPath("$.eventReconciliations[0].paidToOrganizer").value(990))
                .andExpect(jsonPath("$.eventReconciliations[0].pendingPayout").value(-1000))
                .andExpect(jsonPath("$.eventReconciliations[1].pendingPayout").value(-20))
                .andExpect(jsonPath("$.eventReconciliations[2].ticketsSold").value(0))
                .andExpect(jsonPath("$.eventReconciliations[2].netGmv").value(0))
                .andExpect(jsonPath("$.eventReconciliations[2].platformRevenue").value(0))
                .andExpect(jsonPath("$.eventReconciliations[2].paidToOrganizer").value(960))
                .andExpect(jsonPath("$.eventReconciliations[2].pendingPayout").value(-960));

        for (String type : new String[] {"summary_by_event", "transaction_details"}) {
            var response =
                    mvc.perform(
                                    admin(get("/api/admin/revenue/export"))
                                            .param("type", type)
                                            .param("startDate", "2001-01-02")
                                            .param("endDate", "2001-01-02"))
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse();
            String csv = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
            assertTrue(csv.startsWith("\uFEFF"));
            if (type.equals("summary_by_event")) {
                assertEquals(4, csv.lines().count());
                assertTrue(csv.contains(",960.00,-960.00,"));
            } else {
                assertEquals(1, csv.lines().count());
            }
        }
    }

    private java.util.concurrent.Callable<Integer> concurrent(
            java.util.concurrent.CountDownLatch start, Runnable operation) {
        return () -> {
            var context =
                    org.springframework.security.core.context.SecurityContextHolder
                            .createEmptyContext();
            context.setAuthentication(
                    new org.springframework.security.authentication
                            .UsernamePasswordAuthenticationToken(
                            "admin-test",
                            null,
                            java.util.List.of(
                                    new org.springframework.security.core.authority
                                            .SimpleGrantedAuthority("ROLE_ADMIN"))));
            org.springframework.security.core.context.SecurityContextHolder.setContext(context);
            try {
                assertTrue(start.await(5, java.util.concurrent.TimeUnit.SECONDS));
                operation.run();
                return 200;
            } catch (org.springframework.web.server.ResponseStatusException ex) {
                return ex.getStatusCode().value();
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        };
    }

    private void cleanCommittedFixtures(Long secondAdmin, Long eventId) {
        jdbc.update(
                "DELETE FROM admin_audit_logs WHERE actor_account_id=? OR actor_account_id=?",
                adminId,
                secondAdmin == null ? adminId : secondAdmin);
        if (eventId != null) jdbc.update("DELETE FROM events WHERE event_id=?", eventId);
        jdbc.update(
                "DELETE FROM refresh_tokens WHERE account_id IN (?, ?, ?)",
                adminId,
                customerId,
                secondAdmin == null ? adminId : secondAdmin);
        jdbc.update("DELETE FROM users WHERE account_id=?", customerId);
        jdbc.update(
                "DELETE FROM accounts WHERE account_id IN (?, ?, ?)",
                adminId,
                customerId,
                secondAdmin == null ? adminId : secondAdmin);
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentAdminLocksCannotUseAnAlreadyRevokedAuthority() throws Exception {
        long second = account("second-" + suffix + "@test.invalid", "ADMIN");
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var first =
                    executor.submit(
                            concurrent(
                                    start,
                                    () ->
                                            userService.changeStatus(
                                                    second,
                                                    new nhom03.natfuticket.dto.request
                                                            .AdminUserStatusRequest(
                                                            false, "Concurrent test"),
                                                    adminId)));
            var other =
                    executor.submit(
                            concurrent(
                                    start,
                                    () ->
                                            userService.changeStatus(
                                                    adminId,
                                                    new nhom03.natfuticket.dto.request
                                                            .AdminUserStatusRequest(
                                                            false, "Concurrent test"),
                                                    second)));
            start.countDown();
            assertEquals(
                    java.util.Set.of(200, 403),
                    java.util.Set.of(
                            first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                            other.get(20, java.util.concurrent.TimeUnit.SECONDS)));
            assertEquals(
                    1,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM accounts WHERE account_id IN (?,?) AND"
                                    + " is_active=true",
                            Integer.class,
                            adminId,
                            second));
        } finally {
            executor.shutdownNow();
            cleanCommittedFixtures(second, null);
        }
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentEventDecisionsCommitOnlyOneAudit() throws Exception {
        long id = event();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var first =
                    executor.submit(
                            concurrent(
                                    start,
                                    () ->
                                            eventService.review(
                                                    id,
                                                    new nhom03.natfuticket.dto.request
                                                            .AdminEventReviewRequest(
                                                            "PUBLISHED", "Concurrent approve"),
                                                    adminId)));
            var other =
                    executor.submit(
                            concurrent(
                                    start,
                                    () ->
                                            eventService.review(
                                                    id,
                                                    new nhom03.natfuticket.dto.request
                                                            .AdminEventReviewRequest(
                                                            "REJECTED", "Concurrent reject"),
                                                    adminId)));
            start.countDown();
            assertEquals(
                    java.util.Set.of(200, 409),
                    java.util.Set.of(
                            first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                            other.get(20, java.util.concurrent.TimeUnit.SECONDS)));
            assertEquals(
                    1,
                    jdbc.queryForObject(
                            "SELECT count(*) FROM admin_audit_logs WHERE target_type='EVENT' AND"
                                    + " target_id=?",
                            Integer.class,
                            id));
        } finally {
            executor.shutdownNow();
            cleanCommittedFixtures(null, id);
        }
    }
}
