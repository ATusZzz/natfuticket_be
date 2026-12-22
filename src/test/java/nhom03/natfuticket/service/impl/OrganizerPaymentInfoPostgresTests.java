package nhom03.natfuticket.service.impl;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import nhom03.natfuticket.dto.request.AdminPayoutRequest;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.EventPaymentInfoRequest;
import nhom03.natfuticket.service.AdminPayoutService;
import nhom03.natfuticket.service.EventCompletionService;
import nhom03.natfuticket.service.EventRefundService;
import nhom03.natfuticket.service.EventService;
import nhom03.natfuticket.service.OrganizerPaymentInfoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Real PostgreSQL integration & concurrency tests covering event completion,
 * reminder email retries/dedup, payment info CRUD, and Admin payout lock compatibility.
 * Runs ONLY against the disposable isolated PostgreSQL fixture (never shared dev DB).
 */
@EnabledIfSystemProperty(named = "natfu.test.paymentinfo", matches = "true")
@SpringBootTest(properties = {
        "spring.config.import=",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55459/natfu_payment_test",
        "spring.datasource.username=natfu_payment_test",
        "spring.datasource.password=${NATFU_PAYMENT_TEST_PASSWORD:}",
        "spring.data.redis.url=redis://127.0.0.1:1",
        "spring.jpa.show-sql=false",
        "spring.mail.host=127.0.0.1",
        "spring.mail.port=1",
        "spring.mail.username=noreply@natfu.test",
        "spring.mail.password=test-only",
        "cloudinary.cloud-name=test",
        "cloudinary.api-key=test",
        "cloudinary.api-secret=test",
        "app.jwt.secret.access=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.jwt.secret.refresh=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
        "TICKET_QR_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "SEPAY_API_BASE_URL=https://userapi-sandbox.sepay.vn/v2",
        "SEPAY_API_TOKEN=test",
        "SEPAY_WEBHOOK_SECRET=test",
        "SEPAY_BANK_ACCOUNT_ID=test",
        "SEPAY_ACCOUNT_NUMBER=test",
        "SEPAY_BANK_NAME=test",
        "SEPAY_ACCOUNT_NAME=test",
        "SEPAY_PAYMENT_CODE_PREFIX=TEST",
        "SEPAY_DEMO_BUYER_BANK_ACCOUNT_ID=test",
        "SEPAY_DEMO_BUYER_ACCOUNT_NUMBER=test",
        "FRONTEND_URL=https://natfuticket.phucng.dev",
        "app.bookings.expiration-job-enabled=false",
        "app.events.completion-job.enabled=false",
        "app.events.payment-reminder.enabled=true",
        "app.events.payment-reminder.job-enabled=false",
        "app.events.payment-reminder.max-attempts=3",
        "app.events.payment-reminder.retry-delay-seconds=60",
        "app.payout.wait-hours=48"
})
class OrganizerPaymentInfoPostgresTests {

    @Autowired EventCompletionService completionService;
    @Autowired PaymentInfoReminderEmailService reminderEmailService;
    @Autowired OrganizerPaymentInfoService paymentInfoService;
    @Autowired AdminPayoutService adminPayoutService;
    @Autowired EventService eventService;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean JavaMailSender mailSender;
    @MockitoBean CancellationEmailService cancellationEmails;
    @MockitoBean RefundReconciliationJob refundJob;
    @MockitoBean EventRefundService refunds;

    private long organizerUserId;
    private long otherOrganizerUserId;

    @BeforeEach
    void setUp() {
        reset(mailSender);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(Session.getInstance(new Properties())));
        organizerUserId = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id = 2", Long.class);
        otherOrganizerUserId = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id = 3", Long.class);
        SecurityContextHolder.clearContext();
    }

    private long insertEvent(long ownerUserId, String status) {
        String slug = "ev-" + UUID.randomUUID();
        return jdbc.queryForObject(
                """
                INSERT INTO events(organizer_id, category_id, title, slug, status)
                VALUES (?, 1, ?, ?, ?) RETURNING event_id
                """,
                Long.class,
                ownerUserId,
                "Sự kiện " + slug.substring(0, 10),
                slug,
                status);
    }

    private void insertShow(long eventId, Instant start, Instant end, String status) {
        jdbc.update(
                """
                INSERT INTO shows(event_id, venue_id, show_name, start_time, end_time, status)
                VALUES (?, 1, 'Suất diễn', ?, ?, ?)
                """,
                eventId,
                Timestamp.from(start),
                Timestamp.from(end),
                status);
    }

    private void insertPaidSale(long eventId, Instant showEnd, BigDecimal gross, BigDecimal fee) {
        Instant showStart = showEnd.minus(Duration.ofHours(3));
        long showId = jdbc.queryForObject(
                """
                INSERT INTO shows(event_id, venue_id, show_name, start_time, end_time, status)
                VALUES (?, 1, 'Suất chính', ?, ?, 'COMPLETED') RETURNING show_id
                """,
                Long.class,
                eventId,
                Timestamp.from(showStart),
                Timestamp.from(showEnd));
        BigDecimal subtotal = gross.subtract(fee);
        long ticketTypeId = jdbc.queryForObject(
                """
                INSERT INTO ticket_types(show_id, name, price, total_quantity, sold_quantity, reserved_quantity, max_per_order, sale_start_at, sale_end_at)
                VALUES (?, 'VIP', ?, 100, 1, 0, 4, ?, ?) RETURNING ticket_type_id
                """,
                Long.class,
                showId,
                subtotal,
                Timestamp.from(showStart.minus(Duration.ofDays(5))),
                Timestamp.from(showStart.minus(Duration.ofHours(1))));
        String suffix = UUID.randomUUID().toString().replace("-", "");
        long bookingId = jdbc.queryForObject(
                """
                INSERT INTO bookings(user_id, booking_code, contact_name, contact_email, contact_phone,
                    booking_date, expires_at, status, subtotal, platform_fee_amount, total_amount)
                VALUES (4, ?, 'Khách hàng', 'c@example.invalid', '0900000004', ?, ?, 'CONFIRMED', ?, ?, ?)
                RETURNING booking_id
                """,
                Long.class,
                "BK-" + suffix.substring(0, 12),
                Timestamp.from(showStart.minus(Duration.ofDays(2))),
                Timestamp.from(showStart.minus(Duration.ofDays(2)).plus(Duration.ofMinutes(15))),
                subtotal,
                fee,
                gross);
        jdbc.update(
                "INSERT INTO booking_details(booking_id, ticket_type_id, quantity, unit_price, subtotal) VALUES (?, ?, 1, ?, ?)",
                bookingId, ticketTypeId, subtotal, subtotal);
        jdbc.update(
                "INSERT INTO payments(booking_id, transaction_code, amount, status, payment_time) VALUES (?, ?, ?, 'SUCCESS', ?)",
                bookingId, "TXN-" + suffix, gross, Timestamp.from(showStart.minus(Duration.ofDays(2))));
    }

    private static void runAsAdmin(Runnable action) {
        var auth = new UsernamePasswordAuthenticationToken(
                "admin@natfu.test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void completionJobCoversAllShowAndEventStatusCasesIncludingExactBoundary() {
        Instant now = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);

        // 01: Future show -> stays PUBLISHED
        long evFuture = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evFuture, now.plusSeconds(3600), now.plusSeconds(7200), "SCHEDULED");

        // 02: All active shows ended -> COMPLETED
        long evEnded = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evEnded, now.minusSeconds(7200), now.minusSeconds(60), "SCHEDULED");

        // 03: Last show CANCELLED, earlier show ended -> COMPLETED
        long evLastCancelled = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evLastCancelled, now.minusSeconds(7200), now.minusSeconds(60), "SCHEDULED");
        insertShow(evLastCancelled, now.plusSeconds(3600), now.plusSeconds(7200), "CANCELLED");

        // 04: All shows CANCELLED -> stays PUBLISHED
        long evAllCancelled = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evAllCancelled, now.minusSeconds(7200), now.minusSeconds(60), "CANCELLED");

        // 05: No shows -> stays PUBLISHED
        long evNoShows = insertEvent(organizerUserId, "PUBLISHED");

        // 06 & 07: Non-PUBLISHED statuses untouched
        long evDraft = insertEvent(organizerUserId, "DRAFT");
        insertShow(evDraft, now.minusSeconds(7200), now.minusSeconds(60), "SCHEDULED");
        long evCancelled = insertEvent(organizerUserId, "CANCELLED");
        insertShow(evCancelled, now.minusSeconds(7200), now.minusSeconds(60), "CANCELLED");

        // 09: Exact boundary end_time == now -> COMPLETED
        long evExact = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evExact, now.minusSeconds(3600), now, "SCHEDULED");

        // Historical seed event 19 (already marked SKIPPED by migration) -> transitions to COMPLETED but stays SKIPPED
        int completedCount = completionService.completeEligibleEvents(now);
        assertTrue(completedCount >= 3);

        assertEquals("PUBLISHED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evFuture));
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evEnded));
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evLastCancelled));
        assertEquals("PUBLISHED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evAllCancelled));
        assertEquals("PUBLISHED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evNoShows));
        assertEquals("DRAFT", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evDraft));
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evCancelled));
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evExact));

        // Event 19 (historical seed) stays SKIPPED so no historical email spam!
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = 19", String.class));
        assertEquals("SKIPPED", jdbc.queryForObject("SELECT payment_info_reminder_status FROM events WHERE event_id = 19", String.class));

        // 08: Re-running job is idempotent (0 new completions)
        assertEquals(0, completionService.completeEligibleEvents(now));
    }

    @Test
    void emailReminderSendsOnceRetriesOnSmtpFailureStopsAtMaxAndSkipsWhenBankAdded() throws Exception {
        Instant now = Instant.now();

        // Case 13 & 17: Missing bank info -> sends once to organizer1@natfu.test, never duplicates
        long evMissingBank = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evMissingBank, now.minusSeconds(7200), now.minusSeconds(60), "SCHEDULED");

        // Case 14: Already has valid bank info -> SKIPPED, no email sent
        long evHasBank = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(evHasBank, now.minusSeconds(7200), now.minusSeconds(60), "SCHEDULED");
        jdbc.update(
                "INSERT INTO event_payment_infos(event_id, account_holder_name, account_number, bank_name) VALUES (?, 'BTC', '00123456', 'VCB')",
                evHasBank);

        // First force SMTP error to test Case 18 (COMPLETED NOT rolled back) & Case 19 (retry)
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(MimeMessage.class));

        completionService.completeEligibleEvents(now);
        // Wait for async reminder dispatch (or run directly if not yet claimed) to settle after SMTP error
        long deadline = System.currentTimeMillis() + 5000;
        String statusAfterFail = null;
        int attemptsAfterFail = 0;
        while (System.currentTimeMillis() < deadline) {
            statusAfterFail = jdbc.queryForObject(
                    "SELECT payment_info_reminder_status FROM events WHERE event_id = ?", String.class, evMissingBank);
            attemptsAfterFail = jdbc.queryForObject(
                    "SELECT payment_info_reminder_attempts FROM events WHERE event_id = ?", Integer.class, evMissingBank);
            if ("PENDING".equals(statusAfterFail) && attemptsAfterFail >= 1) {
                break;
            }
            if ("PENDING".equals(statusAfterFail) && attemptsAfterFail == 0) {
                reminderEmailService.sendReminderIfEligible(evMissingBank, now);
            }
            Thread.sleep(25);
        }

        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, evMissingBank));
        assertEquals("SKIPPED", jdbc.queryForObject("SELECT payment_info_reminder_status FROM events WHERE event_id = ?", String.class, evHasBank));
        assertEquals("PENDING", statusAfterFail);
        assertTrue(attemptsAfterFail >= 1);

        // Now SMTP recovers; advance past retry delay -> sends successfully!
        reset(mailSender);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(Session.getInstance(new Properties())));
        var captured = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);

        assertTrue(reminderEmailService.sendReminderIfEligible(evMissingBank, now.plusSeconds(120)));
        verify(mailSender, times(1)).send(captured.capture());
        assertEquals("organizer1@natfu.test", captured.getValue().getAllRecipients()[0].toString());
        assertEquals("SENT", jdbc.queryForObject("SELECT payment_info_reminder_status FROM events WHERE event_id = ?", String.class, evMissingBank));

        // Second run must NOT send again (idempotent)
        assertFalse(reminderEmailService.sendReminderIfEligible(evMissingBank, now.plusSeconds(600)));
        verify(mailSender, times(1)).send(any(MimeMessage.class));

        // Case 21: Organizer adds bank info during retry wait -> marked SKIPPED, no email sent
        long evAddedDuringRetry = insertEvent(organizerUserId, "COMPLETED");
        insertShow(evAddedDuringRetry, now.minusSeconds(7200), now.minusSeconds(60), "COMPLETED");
        jdbc.update(
                "UPDATE events SET payment_info_reminder_status = 'PENDING', payment_info_reminder_attempts = 1, payment_info_reminder_next_retry_at = ? WHERE event_id = ?",
                Timestamp.from(now.minusSeconds(10)), evAddedDuringRetry);
        paymentInfoService.upsertPaymentInfo(
                evAddedDuringRetry,
                new EventPaymentInfoRequest("Techcombank", "BAN TO CHUC", "0099887766"),
                organizerUserId);
        assertEquals("SKIPPED", jdbc.queryForObject("SELECT payment_info_reminder_status FROM events WHERE event_id = ?", String.class, evAddedDuringRetry));
        assertFalse(reminderEmailService.sendReminderIfEligible(evAddedDuringRetry, now));

        // Case 20: Max attempts exhausted -> FAILED, stops retrying
        long evMaxRetry = insertEvent(organizerUserId, "COMPLETED");
        insertShow(evMaxRetry, now.minusSeconds(7200), now.minusSeconds(60), "COMPLETED");
        jdbc.update(
                "UPDATE events SET payment_info_reminder_status = 'PENDING', payment_info_reminder_attempts = 2, payment_info_reminder_next_retry_at = ? WHERE event_id = ?",
                Timestamp.from(now.minusSeconds(10)), evMaxRetry);
        doThrow(new MailSendException("SMTP permanent failure")).when(mailSender).send(any(MimeMessage.class));
        assertFalse(reminderEmailService.sendReminderIfEligible(evMaxRetry, now));
        assertEquals("FAILED", jdbc.queryForObject("SELECT payment_info_reminder_status FROM events WHERE event_id = ?", String.class, evMaxRetry));
        assertEquals(3, jdbc.queryForObject("SELECT payment_info_reminder_attempts FROM events WHERE event_id = ?", Integer.class, evMaxRetry));
    }

    @Test
    void staleWorkerCannotRequeueSuccessfullySentReminder() {
        long id = insertEvent(organizerUserId, "COMPLETED");
        Instant now = Instant.now();
        insertShow(id, now.minusSeconds(3600), now.minusSeconds(60), "COMPLETED");
        jdbc.update("UPDATE events SET payment_info_reminder_status='PENDING' WHERE event_id=?", id);
        AtomicInteger sends = new AtomicInteger();
        doAnswer(inv -> {
            if (sends.incrementAndGet() == 1) {
                assertFalse(reminderEmailService.sendReminderIfEligible(id, now.plusSeconds(30)));
                assertFalse(reminderEmailService.sendReminderIfEligible(id, now.plusSeconds(301)));
                // Simulate a different JVM taking over after losing the heartbeat.
                jdbc.update("""
                        UPDATE events SET payment_info_reminder_status='SENT',
                            payment_info_reminder_attempts=payment_info_reminder_attempts+1,
                            payment_info_reminder_sent_at=now(), payment_info_reminder_claimed_at=NULL
                        WHERE event_id=?
                        """, id);
                throw new MailSendException("Stale worker timed out");
            }
            return null;
        }).when(mailSender).send(any(MimeMessage.class));

        assertFalse(reminderEmailService.sendReminderIfEligible(id, now));
        assertEquals("SENT", jdbc.queryForObject(
                "SELECT payment_info_reminder_status FROM events WHERE event_id=?", String.class, id));
        assertFalse(reminderEmailService.sendReminderIfEligible(id, now.plusSeconds(900)));
        assertEquals(1, sends.get());
    }

    @Test
    void retryScanRecoversAbandonedClaimsAndStopsAfterLastAttempt() {
        Instant now = Instant.now();
        long id = insertEvent(organizerUserId, "COMPLETED");
        insertShow(id, now.minusSeconds(7200), now.minusSeconds(3600), "COMPLETED");
        jdbc.update("""
                UPDATE events SET payment_info_reminder_status='PROCESSING',
                    payment_info_reminder_attempts=1, payment_info_reminder_claimed_at=now()-interval '10 minutes'
                WHERE event_id=?
                """, id);
        assertTrue(reminderEmailService.dueReminderIds().contains(id));
        assertTrue(reminderEmailService.sendReminderIfEligible(id, now));
        verify(mailSender, times(1)).send(any(MimeMessage.class));
        jdbc.update("""
                UPDATE events SET payment_info_reminder_status='PROCESSING',
                    payment_info_reminder_attempts=3, payment_info_reminder_claimed_at=now()-interval '10 minutes'
                WHERE event_id=?
                """, id);
        assertFalse(reminderEmailService.dueReminderIds().contains(id));
        assertEquals("FAILED", jdbc.queryForObject(
                "SELECT payment_info_reminder_status FROM events WHERE event_id=?", String.class, id));
    }

    @Test
    void listAndDetailsRequireLastActiveShowEvenForInconsistentStatuses() {
        Instant now = Instant.now();
        long id = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(id, now.plusSeconds(60), now.plusSeconds(3600), "SCHEDULED");
        jdbc.update("""
                INSERT INTO payouts(event_id,payout_code,total_revenue,platform_fee,net_amount,status)
                VALUES (?, ?,100,1,99,'PROCESSING')
                """, id, "REVIEW" + id);
        for (String status : List.of("PUBLISHED", "COMPLETED")) {
            jdbc.update("UPDATE events SET status=? WHERE event_id=?", status, id);
            var row = eventService.getOrganizerEvents(organizerUserId, null).stream()
                    .filter(item -> item.id() == id).findFirst().orElseThrow();
            assertFalse(row.canAccessPaymentInfo());
            assertFalse(row.canCancel());
            assertNull(row.payoutStatus());
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                    () -> paymentInfoService.getPaymentInfo(id, organizerUserId)).getStatusCode());
            assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                    () -> eventService.cancelEvent(id, new CancelEventRequest("Hủy thử"), organizerUserId))
                    .getStatusCode());
            assertEquals(status, jdbc.queryForObject("SELECT status FROM events WHERE event_id=?", String.class, id));
        }
        jdbc.update("DELETE FROM payouts WHERE event_id=?", id);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> paymentInfoService.upsertPaymentInfo(id,
                        new EventPaymentInfoRequest("ABC", "BTC", "001"), organizerUserId)).getStatusCode());
        verifyNoInteractions(refunds);
    }

    @Test
    void organizerCanSaveImmediatelyButAdminMustWait() {
        Instant end = Instant.now().minusSeconds(60);
        long id = insertEvent(organizerUserId, "PUBLISHED");
        insertPaidSale(id, end, new BigDecimal("1000000"), new BigDecimal("50000"));
        var saved = paymentInfoService.upsertPaymentInfo(id,
                new EventPaymentInfoRequest("ABC", "BTC", "001"), organizerUserId);
        assertEquals(Duration.ofHours(48), Duration.between(saved.endedAt(), saved.eligiblePayoutAt()));
        var row = eventService.getOrganizerEvents(organizerUserId, null).stream()
                .filter(item -> item.id() == id).findFirst().orElseThrow();
        assertTrue(row.hasPaymentInfo());
        assertTrue(row.canAccessPaymentInfo());
        assertFalse(row.canCheckIn());
        var schedule = eventService.getTicketSalesStatuses(id, organizerUserId);
        assertEquals(row.status(), schedule.status().name());
        assertEquals(row.endedAt(), schedule.shows().getFirst().endTime());
        assertFalse(row.canCancel());
        runAsAdmin(() -> assertNotNull(adminPayoutService.detail(id, 1L).item().blockedReason()));
    }

    @Test
    void concurrentUpsertPaymentInfoProducesSingleRowWithoutDuplicates() throws Exception {
        Instant now = Instant.now();
        long eventId = insertEvent(organizerUserId, "COMPLETED");
        insertShow(eventId, now.minusSeconds(7200), now.minusSeconds(60), "COMPLETED");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();

        try {
            Future<?> f1 = pool.submit(() -> {
                ready.countDown();
                try { start.await(); } catch (InterruptedException ignored) {}
                paymentInfoService.upsertPaymentInfo(
                        eventId,
                        new EventPaymentInfoRequest("Vietcombank", "CHU TAI KHOAN 1", "001122334455"),
                        organizerUserId);
                successes.incrementAndGet();
            });
            Future<?> f2 = pool.submit(() -> {
                ready.countDown();
                try { start.await(); } catch (InterruptedException ignored) {}
                paymentInfoService.upsertPaymentInfo(
                        eventId,
                        new EventPaymentInfoRequest("BIDV", "CHU TAI KHOAN 2", "009988776655"),
                        organizerUserId);
                successes.incrementAndGet();
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertEquals(2, successes.get());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM event_payment_infos WHERE event_id = ?", Integer.class, eventId));
    }

    @Test
    void organizerPaymentInfoAndAdminPayoutAreConsistentAndFingerprintDetectsChanges() throws Exception {
        // Event ended 60 hours ago (> 48h wait-hours) with valid paid sale
        Instant endedAt = Instant.now().minus(Duration.ofHours(60));
        long eventId = insertEvent(organizerUserId, "COMPLETED");
        insertPaidSale(eventId, endedAt, new BigDecimal("1000000"), new BigDecimal("50000"));

        // 1. Organizer adds bank info (preserving leading 0)
        var saved = paymentInfoService.upsertPaymentInfo(
                eventId,
                new EventPaymentInfoRequest("Vietcombank", "NGUYỄN VĂN A", "001234567890"),
                organizerUserId);
        assertTrue(saved.editable());
        assertEquals("001234567890", saved.paymentInfo().accountNumber());

        // 2. Admin previews payout -> state is READY with fingerprint
        var previewRef = new String[1];
        runAsAdmin(() -> {
            var detail = adminPayoutService.detail(eventId, 1L);
            assertEquals("READY", detail.item().status());
            assertNull(detail.item().blockedReason());
            previewRef[0] = detail.preview();
        });

        // 3. Organizer updates bank info BEFORE Admin creates payout -> fingerprint MUST change!
        Thread.sleep(20);
        paymentInfoService.upsertPaymentInfo(
                eventId,
                new EventPaymentInfoRequest("Techcombank", "NGUYỄN VĂN B", "009988776655"),
                organizerUserId);

        runAsAdmin(() -> {
            // Creating with stale preview must fail with 409!
            ResponseStatusException stale = assertThrows(
                    ResponseStatusException.class,
                    () -> adminPayoutService.create(new AdminPayoutRequest.Create(eventId, previewRef[0]), 1L));
            assertEquals(HttpStatus.CONFLICT, stale.getStatusCode());

            // Refresh preview -> Admin creates payout successfully
            var refreshed = adminPayoutService.detail(eventId, 1L);
            assertNotEquals(previewRef[0], refreshed.preview());
            var created = adminPayoutService.create(new AdminPayoutRequest.Create(eventId, refreshed.preview()), 1L);
            assertEquals("PENDING", created.item().status());
        });

        // 4. While PENDING, Organizer CANNOT edit (HTTP 409)
        ResponseStatusException locked = assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.upsertPaymentInfo(
                        eventId,
                        new EventPaymentInfoRequest("ACB", "SHOULD FAIL", "0011111111"),
                        organizerUserId));
        assertEquals(HttpStatus.CONFLICT, locked.getStatusCode());

        var viewWhilePending = paymentInfoService.getPaymentInfo(eventId, organizerUserId);
        assertFalse(viewWhilePending.editable());
        assertEquals("PENDING", viewWhilePending.payout().status());
        assertEquals(0, new BigDecimal("950000").compareTo(viewWhilePending.payout().netAmount()));

        // 5. Admin rejects payout -> Organizer CAN edit again, status remains REJECTED, netAmount unchanged
        runAsAdmin(() -> {
            var detail = adminPayoutService.detail(eventId, 1L);
            adminPayoutService.decide(
                    detail.item().payoutId(),
                    "reject",
                    new AdminPayoutRequest.Decision(detail.revision(), "Sai số tài khoản", null, detail.preview()),
                    1L);
        });

        Thread.sleep(20);
        var updatedAfterReject = paymentInfoService.upsertPaymentInfo(
                eventId,
                new EventPaymentInfoRequest("MB Bank", "NGUYỄN VĂN C", "005544332211"),
                organizerUserId);
        assertTrue(updatedAfterReject.editable());
        assertEquals("REJECTED", updatedAfterReject.payout().status());
        assertEquals(0, new BigDecimal("950000").compareTo(updatedAfterReject.payout().netAmount()));
        assertEquals("005544332211", updatedAfterReject.paymentInfo().accountNumber());

        // 6. Admin reopens & starts transfer -> sees exact bank info entered by Organizer!
        runAsAdmin(() -> {
            var detail = adminPayoutService.detail(eventId, 1L);
            var reopened = adminPayoutService.decide(
                    detail.item().payoutId(),
                    "reopen",
                    new AdminPayoutRequest.Decision(detail.revision(), "BTC đã cập nhật lại", null, detail.preview()),
                    1L);
            assertEquals("PENDING", reopened.item().status());
            var started = adminPayoutService.decide(
                    reopened.item().payoutId(),
                    "start",
                    new AdminPayoutRequest.Decision(reopened.revision(), null, null, reopened.preview()),
                    1L);
            assertEquals("PROCESSING", started.item().status());
            assertEquals("MB Bank", started.bankName());
            assertEquals("NGUYỄN VĂN C", started.accountHolderName());
            assertEquals("005544332211", started.accountNumber());
        });

        // 7. While PROCESSING, Organizer CANNOT edit (409) & another organizer gets 403
        assertEquals(HttpStatus.CONFLICT, assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.upsertPaymentInfo(
                        eventId, new EventPaymentInfoRequest("MB Bank", "X", "001122"), organizerUserId)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.getPaymentInfo(eventId, otherOrganizerUserId)).getStatusCode());

        runAsAdmin(() -> {
            var detail = adminPayoutService.detail(eventId, 1L);
            adminPayoutService.confirm(detail.item().payoutId(), new AdminPayoutRequest.Confirm(
                    detail.revision(), "TEST-" + eventId, Instant.now(), new BigDecimal("950000"), true, "Test"), 1L);
        });
        var paid = paymentInfoService.getPaymentInfo(eventId, organizerUserId);
        assertFalse(paid.editable());
        assertEquals("COMPLETED", paid.payout().status());
        assertNotNull(paid.payout().transferredAt());
        assertEquals(0, new BigDecimal("950000").compareTo(paid.payout().netAmount()));
    }

    @Test
    void concurrentOrganizerUpdateAndAdminCreateNeverCorruptsLockedBankInfo() throws Exception {
        Instant endedAt = Instant.now().minus(Duration.ofHours(60));
        long eventId = insertEvent(organizerUserId, "COMPLETED");
        insertPaidSale(eventId, endedAt, new BigDecimal("500000"), new BigDecimal("25000"));
        paymentInfoService.upsertPaymentInfo(
                eventId,
                new EventPaymentInfoRequest("Vietcombank", "INITIAL HOLDER", "001000000001"),
                organizerUserId);

        String[] preview = new String[1];
        runAsAdmin(() -> preview[0] = adminPayoutService.detail(eventId, 1L).preview());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> adminFuture = pool.submit(() -> {
                ready.countDown();
                start.await();
                boolean[] created = {false};
                runAsAdmin(() -> {
                    try {
                        adminPayoutService.create(new AdminPayoutRequest.Create(eventId, preview[0]), 1L);
                        created[0] = true;
                    } catch (ResponseStatusException ex) {
                        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
                    }
                });
                return created[0];
            });

            Future<Boolean> orgFuture = pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    paymentInfoService.upsertPaymentInfo(
                            eventId,
                            new EventPaymentInfoRequest("ACB", "UPDATED HOLDER", "009999999999"),
                            organizerUserId);
                    return true;
                } catch (ResponseStatusException ex) {
                    assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
                    return false;
                }
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            boolean adminWon = adminFuture.get(15, TimeUnit.SECONDS);
            boolean orgWon = orgFuture.get(15, TimeUnit.SECONDS);

            // Exactly ONE of the two racing mutations can win:
            // - If Admin won first: Organizer got 409 and bank info remained INITIAL HOLDER.
            // - If Organizer won first: Admin got 409 (fingerprint mismatch) and no payout was created.
            assertTrue(adminWon ^ orgWon, "Exactly one racing operation must succeed; got adminWon=" + adminWon + " orgWon=" + orgWon);
            if (adminWon) {
                assertEquals("001000000001", jdbc.queryForObject(
                        "SELECT account_number FROM event_payment_infos WHERE event_id = ?", String.class, eventId));
            } else {
                assertEquals(0, jdbc.queryForObject(
                        "SELECT COUNT(*) FROM payouts WHERE event_id = ?", Integer.class, eventId));
                assertEquals("009999999999", jdbc.queryForObject(
                        "SELECT account_number FROM event_payment_infos WHERE event_id = ?", String.class, eventId));
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentSchedulerAndCancelEventNeverLeavesInconsistentState() throws Exception {
        Instant now = Instant.now();
        long eventId = insertEvent(organizerUserId, "PUBLISHED");
        insertShow(eventId, now.minusSeconds(3600), now.minusSeconds(10), "SCHEDULED");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Integer> schedulerFuture = pool.submit(() -> {
                ready.countDown();
                start.await();
                return completionService.completeEligibleEvents(now);
            });
            Future<Boolean> cancelFuture = pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    eventService.cancelEvent(eventId, new CancelEventRequest("Hủy sau khi kết thúc"), organizerUserId);
                    return true;
                } catch (ResponseStatusException ex) {
                    assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
                    return false;
                }
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            schedulerFuture.get(15, TimeUnit.SECONDS);
            boolean cancelSucceeded = cancelFuture.get(15, TimeUnit.SECONDS);

            // Since show already ended, cancellation MUST be rejected with 409 and never become CANCELLED.
            assertFalse(cancelSucceeded);
            String afterRaceStatus = jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, eventId);
            assertNotEquals("CANCELLED", afterRaceStatus);
            // If SKIP LOCKED skipped while cancelEvent held the lock briefly, next scheduler tick completes it.
            if ("PUBLISHED".equals(afterRaceStatus)) {
                completionService.completeEligibleEvents(now);
            }
            assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM events WHERE event_id = ?", String.class, eventId));
        } finally {
            pool.shutdownNow();
        }
    }
}
