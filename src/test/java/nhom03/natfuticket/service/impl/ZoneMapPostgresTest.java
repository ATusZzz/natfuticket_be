package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.Point;
import nhom03.natfuticket.dto.request.CreateEventRequest.ShowRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.TicketTypeRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.VenueRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.ZoneRequest;
import nhom03.natfuticket.service.EventService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "natfu.test.zonemap", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55449/postgres",
        "spring.datasource.username=zone_test", "spring.datasource.password=",
        "spring.data.redis.url=redis://127.0.0.1:1", "spring.jpa.show-sql=false",
        "spring.mail.username=test@example.invalid", "spring.mail.password=test-only",
        "cloudinary.cloud-name=test", "cloudinary.api-key=test", "cloudinary.api-secret=test",
        "app.jwt.secret.access=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.jwt.secret.refresh=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
        "TICKET_QR_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "SEPAY_API_BASE_URL=https://userapi-sandbox.sepay.vn/v2", "SEPAY_API_TOKEN=test", "SEPAY_WEBHOOK_SECRET=test",
        "SEPAY_BANK_ACCOUNT_ID=test", "SEPAY_ACCOUNT_NUMBER=test", "SEPAY_BANK_NAME=test",
        "SEPAY_ACCOUNT_NAME=test", "SEPAY_PAYMENT_CODE_PREFIX=TEST", "SEPAY_DEMO_BUYER_BANK_ACCOUNT_ID=test",
        "SEPAY_DEMO_BUYER_ACCOUNT_NUMBER=test", "FRONTEND_URL=http://127.0.0.1:1",
        "app.bookings.expiration-job-enabled=false"
})
class ZoneMapPostgresTest {
    @Autowired EventService service;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean CancellationEmailService cancellationEmailService;
    @MockitoBean RefundReconciliationJob refundReconciliationJob;

    private static ZoneRequest zone(double x) {
        return new ZoneRequest(List.of(new Point(x, 10.0), new Point(x + 10, 10.0), new Point(x + 10, 30.0), new Point(x, 30.0)));
    }

    private static CreateEventRequest request(String map, List<ZoneRequest> zones, String color) {
        return request(map, zones, color, null);
    }

    private static CreateEventRequest request(String map, List<ZoneRequest> zones, String color, String banner) {
        Instant start = Instant.now().plus(30, ChronoUnit.DAYS);
        var ticket = new TicketTypeRequest("Vé thường", null, BigDecimal.valueOf(100000), 100, 8,
                start.minus(20, ChronoUnit.DAYS), start.minus(1, ChronoUnit.DAYS), color, zones);
        return new CreateEventRequest("Kiểm thử sơ đồ", 1, null, null, banner, map, "DRAFT",
                new VenueRequest("Nhà hát", "Địa chỉ", "Hà Nội", 200),
                List.of(new ShowRequest("Suất 1", start, start.plus(2, ChronoUnit.HOURS), List.of(ticket))));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void bannerCanBeCreatedReplacedAndRemovedFromDraft() {
        Long owner = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id=2", Long.class);
        var created = service.createEvent(request(null, List.of(), null, "https://example.test/banner-a.png"), owner);
        Long eventId = created.eventId();
        assertEquals("https://example.test/banner-a.png", jdbc.queryForObject(
                "SELECT image_url FROM images WHERE event_id=? AND type='BANNER'", String.class, eventId));
        service.updateEvent(eventId, request(null, List.of(), null, "https://example.test/banner-b.png"), owner);
        assertEquals("https://example.test/banner-b.png", jdbc.queryForObject(
                "SELECT image_url FROM images WHERE event_id=? AND type='BANNER'", String.class, eventId));
        service.updateEvent(eventId, request(null, List.of(), null, null), owner);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM images WHERE event_id=? AND type='BANNER'", Integer.class, eventId));
    }

    @Test
    void createUpdateAndRemoveZonesRemainConsistentWithTicketAndImage() {
        Long owner = jdbc.queryForObject("SELECT user_id FROM users WHERE account_id=2", Long.class);
        var created = service.createEvent(request("https://example.test/map.png", List.of(zone(10), zone(60)), "#2459B4"), owner);
        Long eventId = created.eventId();
        assertEquals(2, countZones(eventId));
        assertEquals(2, jdbc.queryForObject("""
                SELECT count(*) FROM map_zones z JOIN ticket_types t ON t.ticket_type_id=z.ticket_type_id
                JOIN shows s ON s.show_id=t.show_id JOIN images i ON i.image_id=z.map_image_id
                WHERE z.event_id=? AND s.event_id=z.event_id AND i.event_id=z.event_id AND i.type='SEAT_MAP'
                  AND t.color_code='#2459B4' AND z.shape->>'type'='polygon'
                  AND (z.shape->'points'->0->>'y')::numeric=10
                """, Integer.class, eventId));
        Long oldTicket = jdbc.queryForObject("SELECT ticket_type_id FROM map_zones WHERE event_id=? LIMIT 1", Long.class, eventId);

        service.updateEvent(eventId, request("https://example.test/map.png", List.of(zone(25)), "#A93624"), owner);
        assertEquals(1, countZones(eventId));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM map_zones z JOIN ticket_types t ON t.ticket_type_id=z.ticket_type_id
                WHERE z.event_id=? AND t.ticket_type_id<>? AND t.color_code='#A93624'
                  AND (z.shape->'points'->0->>'x')::numeric=25
                """, Integer.class, eventId, oldTicket));

        assertThrows(ResponseStatusException.class, () ->
                service.updateEvent(eventId, request(null, List.of(zone(30)), "#2459B4"), owner));
        assertEquals(1, countZones(eventId), "Một lần lưu lỗi không được xóa dữ liệu đã lưu trước đó");

        service.updateEvent(eventId, request(null, List.of(), "#A93624"), owner);
        assertEquals(0, countZones(eventId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM images WHERE event_id=? AND type='SEAT_MAP'", Integer.class, eventId));
    }

    private int countZones(Long eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM map_zones WHERE event_id=?", Integer.class, eventId);
    }
}
