package nhom03.natfuticket.controller;

import jakarta.persistence.EntityManagerFactory;
import nhom03.natfuticket.service.EventDetailService;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@EnabledIfSystemProperty(named = "natfu.test.database", matches = "true")
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:55439/natfu_ticket_dev_nwte",
        "spring.datasource.username=natfu_verify",
        "spring.datasource.password=",
        "spring.mail.username=test@example.invalid",
        "spring.mail.password=test-only",
        "spring.data.redis.url=redis://127.0.0.1:1",
        "app.jwt.secret.access=events-test-only-access-key-at-least-32-bytes",
        "app.jwt.secret.refresh=events-test-only-refresh-key-at-least-32-bytes",
        "app.events.time-zone=Asia/Ho_Chi_Minh",
        "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc
class EventDetailApiTests {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EventDetailService service;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    void guestCanReadPublishedEventWithCorrectShowTicketsAndCloudinaryImages() throws Exception {
        // Kiểm tra: trả sự kiện công khai kèm suất diễn, vé và ảnh.
        mvc.perform(get("/api/events/natfu-live-concert"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("natfu-live-concert"))
                .andExpect(jsonPath("$.category.slug").value("music"))
                .andExpect(jsonPath("$.description.type").value("INTRODUCTION"))
                .andExpect(jsonPath("$.description.url").isString())
                .andExpect(jsonPath("$.images[?(@.type == 'INTRODUCTION')]").isEmpty())
                .andExpect(jsonPath("$.organizer.name").value("Ban tổ chức NATFU Music"))
                .andExpect(jsonPath("$.organizer.avatarUrl").isString())
                .andExpect(jsonPath("$.organizer.email").doesNotExist())
                .andExpect(jsonPath("$.organizer.account").doesNotExist())
                .andExpect(jsonPath("$.shows[*].id", contains(1, 2)))
                .andExpect(jsonPath("$.shows[0].ticketTypes[*].id", contains(1, 2, 3)))
                .andExpect(jsonPath("$.shows[0].ticketTypes[0].remainingQuantity").value(19999))
                .andExpect(jsonPath("$.shows[1].ticketTypes[*].id", contains(4)))
                .andExpect(jsonPath("$.images.length()").value(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "su-kien-dang-soan", "workshop-spring-boot-cho-duyet", "trien-lam-mau-bi-tu-choi", "le-hoi-da-huy"})
    void missingOrNonPublicEventsReturn404UsingErrorResponse(String slug) throws Exception {
        // Kiểm tra: trả 404 cho sự kiện không tồn tại hoặc chưa công khai.
        mvc.perform(get("/api/events/{slug}", slug))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Không tìm thấy sự kiện."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.path").value("/api/events/" + slug));
    }

    @Test
    void completedEventRemainsPublicAndSoldOutShowDoesNotDisappear() throws Exception {
        // Kiểm tra: giữ thông tin sự kiện đã kết thúc và suất diễn hết vé.
        mvc.perform(get("/api/events/concert-da-ket-thuc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.shows[0].status").value("COMPLETED"));
        mvc.perform(get("/api/events/workshop-backend-orm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shows[*].id", contains(4, 22)))
                .andExpect(jsonPath("$.shows[0].ticketTypes[0].remainingQuantity").value(0))
                .andExpect(jsonPath("$.shows[1].ticketTypes").isEmpty());
    }

    @Test
    void onlyCancelledShowsProduceAnEmptyShowList() throws Exception {
        // Kiểm tra: loại suất diễn đã hủy khỏi danh sách.
        mvc.perform(get("/api/events/san-khau-cuoi-tuan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shows").isEmpty());
    }

    @Test
    @Transactional
    void publishedEventCanHaveNoShowsImagesOrOrganizerAvatar() throws Exception {
        // Kiểm tra: hiển thị được sự kiện thiếu suất diễn, ảnh hoặc avatar.
        jdbc.update("UPDATE events SET status = 'PUBLISHED' WHERE event_id = 4");
        mvc.perform(get("/api/events/su-kien-dang-soan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shows").isEmpty())
                .andExpect(jsonPath("$.images").isEmpty())
                .andExpect(jsonPath("$.thumbnailUrl").isEmpty())
                .andExpect(jsonPath("$.description").isEmpty())
                .andExpect(jsonPath("$.organizer.avatarUrl").isEmpty());
    }

    @Test
    void loadsDetailsWithThreeStatementsRegardlessOfShowOrTicketCount() {
        // Kiểm tra: giữ số truy vấn ổn định khi tăng số suất diễn và loại vé.
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            service.getDetail("natfu-live-concert");
            assertEquals(3, statistics.getPrepareStatementCount());
            statistics.clear();
            service.getDetail("workshop-backend-orm");
            assertEquals(3, statistics.getPrepareStatementCount());
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void showcaseIncludesImagesSeatMapOrganizerAndTicketsForBothVenues() throws Exception {
        // Kiểm tra: trả đầy đủ nội dung và loại vé ở từng địa điểm.
        mvc.perform(get("/api/events/sac-mau-am-nhac-2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description.id").value(20))
                .andExpect(jsonPath("$.description.type").value("INTRODUCTION"))
                .andExpect(jsonPath("$.organizer.avatarUrl").isString())
                .andExpect(jsonPath("$.images[*].type", contains("SEAT_MAP", "BANNER", "GALLERY", "GALLERY")))
                .andExpect(jsonPath("$.shows[*].id", contains(23, 24)))
                .andExpect(jsonPath("$.shows[*].venue.id", contains(2, 1)))
                .andExpect(jsonPath("$.shows[0].ticketTypes.length()").value(4))
                .andExpect(jsonPath("$.shows[1].ticketTypes.length()").value(3))
                .andExpect(jsonPath("$.shows[0].ticketTypes[0].price").value(0));
    }

    @Test
    @Transactional
    void introductionImageCannotBeAssignedToTwoEvents() {
        // Kiểm tra: không dùng chung ảnh giới thiệu cho hai sự kiện.
        Long imageId = jdbc.queryForObject("SELECT description_image_id FROM events WHERE event_id = 1", Long.class);
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE events SET description_image_id = ? WHERE event_id = 2", imageId));
    }
}
