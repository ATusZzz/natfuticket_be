package nhom03.natfuticket.service.impl;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.CreateStaffRequest;
import nhom03.natfuticket.service.StaffEventService;
import nhom03.natfuticket.service.EventRefundService;
import nhom03.natfuticket.service.EventService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Runs only against the explicitly provisioned disposable PostgreSQL fixture. */
@EnabledIfSystemProperty(named = "natfu.test.zonemap", matches = "true")
@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:postgresql://127.0.0.1:55449/postgres",
        "spring.datasource.username=zone_test", "spring.datasource.password=", "spring.data.redis.url=redis://127.0.0.1:1",
        "spring.jpa.show-sql=false", "spring.mail.username=test@example.invalid", "spring.mail.password=test-only",
        "cloudinary.cloud-name=test", "cloudinary.api-key=test", "cloudinary.api-secret=test",
        "app.jwt.secret.access=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.jwt.secret.refresh=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
        "TICKET_QR_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "SEPAY_API_BASE_URL=https://userapi-sandbox.sepay.vn/v2", "SEPAY_API_TOKEN=test", "SEPAY_WEBHOOK_SECRET=test",
        "SEPAY_BANK_ACCOUNT_ID=test", "SEPAY_ACCOUNT_NUMBER=test", "SEPAY_BANK_NAME=test", "SEPAY_ACCOUNT_NAME=test",
        "SEPAY_PAYMENT_CODE_PREFIX=TEST", "SEPAY_DEMO_BUYER_BANK_ACCOUNT_ID=test", "SEPAY_DEMO_BUYER_ACCOUNT_NUMBER=test",
        "FRONTEND_URL=http://127.0.0.1:1", "app.bookings.expiration-job-enabled=false"
})
@Transactional
class OrganizerPostgresIntegrationTests {
    @Autowired EventService service;
    @Autowired StaffEventService staffEvents;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean CancellationEmailService cancellationEmails;
    @MockitoBean RefundReconciliationJob refundJob;
    @MockitoBean EventRefundService refunds;

    @Test
    void staffIsBoundToOneEventAndProgressIsScopedToItsShows() {
        var staff = service.createStaff(1L, 2L, new CreateStaffRequest("Nhân viên kiểm thử",
                "gate-" + UUID.randomUUID() + "@example.invalid", "0912345678", "TestPass123"));
        var event = staffEvents.schedule(staff.accountId());
        assertEquals(1L, event.id());
        assertTrue(event.shows().size() >= 2);
        var totals = staffEvents.progress(staff.accountId(), null);
        assertEquals(service.getCheckInProgress(1L, 2L), totals);
        long valid = 0, checked = 0;
        for (var show : event.shows()) {
            var counts = staffEvents.progress(staff.accountId(), show.showId());
            valid += counts.validTickets();
            checked += counts.checkedInTickets();
        }
        assertEquals(totals.validTickets(), valid);
        assertEquals(totals.checkedInTickets(), checked);
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () ->
                jdbc.update("INSERT INTO staff_assignments(event_id,account_id) VALUES (2,?)", staff.accountId()));
    }

    @Test
    void stockRevenueAndCheckInStatisticsUseRealDatabaseRows() {
        String suffix = UUID.randomUUID().toString();
        long owner = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id=2", Long.class);
        long event = jdbc.queryForObject("""
                INSERT INTO events(organizer_id,category_id,title,slug,status)
                VALUES (?,1,'Organizer integration',?,'PUBLISHED') RETURNING event_id
                """, Long.class, owner, "test-" + suffix);
        long show = jdbc.queryForObject("""
                INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time)
                VALUES (?,1,'Show',clock_timestamp()+interval '10 days',clock_timestamp()+interval '11 days') RETURNING show_id
                """, Long.class, event);
        long type = jdbc.queryForObject("""
                INSERT INTO ticket_types(show_id,name,price,total_quantity,sold_quantity,reserved_quantity,max_per_order,sale_start_at,sale_end_at)
                VALUES (?,'VIP',100,10,2,3,4,clock_timestamp()-interval '1 day',clock_timestamp()+interval '2 days') RETURNING ticket_type_id
                """, Long.class, show);
        long booking = jdbc.queryForObject("""
                INSERT INTO bookings(user_id,booking_code,contact_name,contact_email,contact_phone,booking_date,expires_at,status,subtotal,total_amount)
                VALUES (4,?,'Test','test@example.invalid','0900000000',clock_timestamp(),clock_timestamp()+interval '1 hour','CONFIRMED',200,200) RETURNING booking_id
                """, Long.class, "TEST-" + suffix);
        long detail = jdbc.queryForObject("""
                INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal) VALUES (?,?,2,100,200) RETURNING booking_detail_id
                """, Long.class, booking, type);
        jdbc.update("INSERT INTO payments(booking_id,transaction_code,amount,status,payment_time) VALUES (?,?,200,'SUCCESS',clock_timestamp())", booking, "PAY-A-" + suffix);
        jdbc.update("INSERT INTO payments(booking_id,transaction_code,amount,status,payment_time) VALUES (?,?,200,'SUCCESS',clock_timestamp())", booking, "PAY-B-" + suffix);
        jdbc.update("""
                INSERT INTO tickets(booking_detail_id,ticket_type_id,show_id,ticket_code,status,holder_name,holder_email,holder_phone,qr_token_hash,is_checked_in,check_in_time)
                VALUES (?,?,?,?,'USED','Guest','guest@example.invalid','0900000000',?,true,clock_timestamp())
                """, detail, type, show, "T-" + suffix, "qr-" + suffix);

        var quantity = service.getTicketQuantities(event, owner).shows().getFirst().ticketTypes().getFirst();
        assertEquals(2, quantity.soldQuantity());
        assertEquals(3, quantity.heldQuantity());
        assertEquals(5, quantity.availableQuantity());
        var revenue = service.getEventRevenue(event, owner);
        assertEquals(0, new BigDecimal("200").compareTo(revenue.totalRevenue()), "Nhiều payment thành công của cùng đơn không được nhân đôi doanh thu");
        var progress = service.getCheckInProgress(event, owner);
        assertEquals(1, progress.validTickets());
        assertEquals(1, progress.checkedInTickets());
        assertEquals(100, progress.percentage());
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var statistics = service.getEventStatistics(event, owner, today, today);
        assertEquals(10, statistics.issuedTickets());
        assertEquals(2, statistics.soldTickets());
        assertEquals(1, statistics.checkedInTickets());
        assertEquals(50, statistics.checkInPercentage());
        assertEquals(2, statistics.dailySales().getFirst().ticketsSold());
    }

    @Test
    void repeatedSuccessfulPaymentsCountOnceOnFirstSuccessDayAcrossDateFilters() {
        String suffix = UUID.randomUUID().toString();
        long owner = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id=2", Long.class);
        long event = jdbc.queryForObject("""
                INSERT INTO events(organizer_id,category_id,title,slug,status)
                VALUES (?,1,'Daily sales integration',?,'PUBLISHED') RETURNING event_id
                """, Long.class, owner, "daily-" + suffix);
        long show = jdbc.queryForObject("""
                INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time)
                VALUES (?,1,'Show',clock_timestamp()+interval '10 days',clock_timestamp()+interval '11 days') RETURNING show_id
                """, Long.class, event);
        long vip = jdbc.queryForObject("""
                INSERT INTO ticket_types(show_id,name,price,total_quantity,sold_quantity,max_per_order,sale_start_at,sale_end_at)
                VALUES (?,'VIP',100,10,2,4,clock_timestamp()-interval '1 day',clock_timestamp()+interval '2 days') RETURNING ticket_type_id
                """, Long.class, show);
        long standard = jdbc.queryForObject("""
                INSERT INTO ticket_types(show_id,name,price,total_quantity,sold_quantity,max_per_order,sale_start_at,sale_end_at)
                VALUES (?,'Standard',100,10,1,4,clock_timestamp()-interval '1 day',clock_timestamp()+interval '2 days') RETURNING ticket_type_id
                """, Long.class, show);
        long booking = jdbc.queryForObject("""
                INSERT INTO bookings(user_id,booking_code,contact_name,contact_email,contact_phone,booking_date,expires_at,status,subtotal,total_amount)
                VALUES (4,?,'Test','test@example.invalid','0900000000',clock_timestamp(),clock_timestamp()+interval '1 hour','CONFIRMED',300,300) RETURNING booking_id
                """, Long.class, "DAILY-" + suffix);
        jdbc.update("INSERT INTO booking_details(booking_id,ticket_type_id,quantity,unit_price,subtotal) VALUES (?,?,2,100,200),(?,?,1,100,100)",
                booking, vip, booking, standard);
        jdbc.update("""
                INSERT INTO payments(booking_id,transaction_code,amount,status,payment_time)
                VALUES (?, ?, 300, 'FAILED', TIMESTAMPTZ '2027-01-30 12:00:00+07'),
                       (?, ?, 300, 'SUCCESS', TIMESTAMPTZ '2027-02-01 00:30:00+07'),
                       (?, ?, 300, 'SUCCESS', TIMESTAMPTZ '2027-02-02 00:30:00+07')
                """, booking, "FAILED-" + suffix, booking, "SUCCESS-A-" + suffix, booking, "SUCCESS-B-" + suffix);

        LocalDate firstDay = LocalDate.of(2027, 2, 1);
        var first = service.getEventStatistics(event, owner, firstDay, firstDay).dailySales();
        assertEquals(1, first.size());
        assertEquals("2027-02-01", first.getFirst().day());
        assertEquals(3, first.getFirst().ticketsSold());
        assertTrue(service.getEventStatistics(event, owner, firstDay.plusDays(1), firstDay.plusDays(1)).dailySales().isEmpty());
        assertTrue(service.getEventStatistics(event, owner, firstDay.minusDays(2), firstDay.minusDays(2)).dailySales().isEmpty());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void cancellationRollsBackEventAndShowWhenRefundCreationFails() {
        long owner = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id=2", Long.class);
        long event = jdbc.queryForObject("""
                INSERT INTO events(organizer_id,category_id,title,slug,status)
                VALUES (?,1,'Rollback integration',?,'PUBLISHED') RETURNING event_id
                """, Long.class, owner, "rollback-" + UUID.randomUUID());
        long show = jdbc.queryForObject("""
                INSERT INTO shows(event_id,venue_id,show_name,start_time,end_time)
                VALUES (?,1,'Show',clock_timestamp()+interval '10 days',clock_timestamp()+interval '11 days') RETURNING show_id
                """, Long.class, event);
        try {
            when(refunds.requestRefundsForCancelledEvent(event)).thenThrow(new IllegalStateException("refund failed"));
            assertThrows(IllegalStateException.class, () -> service.cancelEvent(event, new CancelEventRequest("Test"), owner));
            assertEquals("PUBLISHED", jdbc.queryForObject("SELECT status FROM events WHERE event_id=?", String.class, event));
            assertEquals("SCHEDULED", jdbc.queryForObject("SELECT status FROM shows WHERE show_id=?", String.class, show));
        } finally {
            jdbc.update("DELETE FROM shows WHERE show_id=? AND event_id=?", show, event);
            jdbc.update("DELETE FROM events WHERE event_id=?", event);
        }
    }
}
