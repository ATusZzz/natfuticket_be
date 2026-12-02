package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.EventService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named="natfu.test.organizerbookings", matches="true")
@SpringBootTest(properties={
    "spring.datasource.url=jdbc:postgresql://127.0.0.1:55449/natfu_verify_db",
    "spring.datasource.username=natfu_verify", "spring.datasource.password=",
    "spring.data.redis.url=redis://127.0.0.1:1", "spring.jpa.show-sql=false",
    "spring.mail.username=test@example.invalid", "spring.mail.password=test-only"
})
@Transactional
class OrganizerBookingDatabaseTest {
    @Autowired EventService service;
    @Autowired EventRepository events;
    @Autowired JdbcTemplate jdbc;

    @Test
    void filteringOneTypeRetainsAllTicketLinesAndDetailIsEventScoped() {
        long owner = events.findById(1L).orElseThrow().getOrganizer().getUserId();
        var all = service.getEventBookings(1L, owner, "", null, null, 0, 10);
        var unfiltered = all.items().stream().filter(item -> item.bookingId() == 1L).findFirst().orElseThrow();
        assertEquals(2, unfiltered.ticketLines().size());
        var filtered = service.getEventBookings(1L, owner, "", null, 1L, 0, 10);
        var item = filtered.items().stream().filter(row -> row.bookingId() == 1L).findFirst().orElseThrow();
        assertEquals(3, item.ticketQuantity());
        assertEquals(2, item.ticketLines().size());
        assertNotNull(item.ticketLines().getFirst().showName());
        var detail = service.getEventBookingDetail(1L, owner, 1L);
        assertEquals("VNPAY", detail.paymentMethod());
        assertFalse(detail.tickets().isEmpty());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> service.getEventBookingDetail(1L, owner, 4L));
    }

    @Test
    void detailsReturnCheckInAndRefundCompletionTimes() {
        long owner = events.findById(1L).orElseThrow().getOrganizer().getUserId();
        jdbc.update("UPDATE tickets SET status='USED', is_checked_in=true, check_in_time=clock_timestamp() WHERE ticket_id=(SELECT t.ticket_id FROM tickets t JOIN booking_details d ON d.booking_detail_id=t.booking_detail_id WHERE d.booking_id=1 LIMIT 1)");
        Long receiptId = jdbc.queryForObject("INSERT INTO payment_receipts(provider, provider_transaction_id, account_number, amount, paid_at, status, raw_payload, received_at, booking_id) VALUES ('TEST','detail-test','test',1000,clock_timestamp(),'CONFIRMED','{}',clock_timestamp(),1) RETURNING receipt_id", Long.class);
        jdbc.update("INSERT INTO refunds(receipt_id,business_key,amount,reason,idempotency_key,status,attempt_count,created_at,completed_at) VALUES (?,'detail-test',1000,'EVENT_CANCELLED','detail-test','SUCCEEDED',1,clock_timestamp(),clock_timestamp())", receiptId);
        var detail = service.getEventBookingDetail(1L, owner, 1L);
        assertTrue(detail.tickets().stream().anyMatch(ticket -> "USED".equals(ticket.status()) && ticket.checkInTime() != null));
        assertEquals(1, detail.refunds().size());
        assertNotNull(detail.refunds().getFirst().completedAt());
    }
}
