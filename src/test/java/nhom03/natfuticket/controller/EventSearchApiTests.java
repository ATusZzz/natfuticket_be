package nhom03.natfuticket.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Dùng PostgreSQL test riêng trên loopback, đã nạp database/natfu_ticket.sql.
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
class EventSearchApiTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void guestCanListPublishedEventsWithoutDuplicateShows() throws Exception {
        mvc.perform(get("/api/events").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains(
                        "chay-bo-binh-minh-5k", "kich-dem-trang",
                        "sac-mau-duong-dai", "natfu-live-concert", "le-hoi-huong-vi-viet",
                        "workshop-nhiep-anh-duong-pho", "sac-mau-am-nhac-2026", "giai-dieu-thanh-pho",
                        "acoustic-moc-giai-dieu-cao-nguyen", "dem-nhac-acoustic-viet",
                        "ngay-hoi-cau-long", "workshop-backend-orm",
                        "trien-lam-anh-sang", "khong-gian-am-thuc-mien-tay"
                )))
                .andExpect(jsonPath("$.items[0].thumbnailUrl").isString())
                .andExpect(jsonPath("$.total").value(14))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void paginationCountsDistinctEventsEvenWhenPageIsEmpty() throws Exception {
        mvc.perform(get("/api/events").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value("chay-bo-binh-minh-5k"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(14))
                .andExpect(jsonPath("$.hasMore").value(true));

        mvc.perform(get("/api/events").param("size", "1").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].slug").value("kich-dem-trang"))
                .andExpect(jsonPath("$.page").value(1));

        mvc.perform(get("/api/events").param("size", "1").param("page", "99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.total").value(14))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void searchMatchesVietnameseTitleWithAndWithoutAccents() throws Exception {
        for (String keyword : new String[]{"ĐÊM NHẠC", "dem nhac"}) {
            mvc.perform(get("/api/events").param("q", keyword))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].slug", contains("dem-nhac-acoustic-viet")));
        }

        mvc.perform(get("/api/events").param("q", "Nhà hát Hòa Bình"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void mixedTicketEventShowsThePriceOfTheSelectedTicketType() throws Exception {
        mvc.perform(get("/api/events")
                        .param("city", "Thành phố Hồ Chí Minh")
                        .param("category", "acoustic")
                        .param("ticketType", "fee"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("dem-nhac-acoustic-viet")))
                .andExpect(jsonPath("$.items[0].priceFrom").value(1_200_000));

        mvc.perform(get("/api/events")
                        .param("city", "Thành phố Hồ Chí Minh")
                        .param("category", "acoustic")
                        .param("ticketType", "free"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("dem-nhac-acoustic-viet")))
                .andExpect(jsonPath("$.items[0].priceFrom").value(0));
    }

    @Test
    @Transactional
    void locationAndVietnameseDateMustMatchTheSameUncancelledShow() throws Exception {
        jdbc.update("""
                UPDATE shows
                SET venue_id = 1, start_time = TIMESTAMPTZ '2099-02-01 16:59:59+00',
                    end_time = TIMESTAMPTZ '2099-02-01 19:00:00+00'
                WHERE show_id = 1
                """);
        jdbc.update("""
                UPDATE shows
                SET venue_id = 2, start_time = TIMESTAMPTZ '2099-02-01 17:00:00+00',
                    end_time = TIMESTAMPTZ '2099-02-01 20:00:00+00'
                WHERE show_id = 2
                """);

        mvc.perform(get("/api/events").param("q", "natfu").param("city", "Hà Nội")
                        .param("from", "2099-02-02").param("to", "2099-02-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());

        var matchingShow = get("/api/events").param("q", "natfu")
                .param("city", "Thành phố Hồ Chí Minh")
                .param("from", "2099-02-02").param("to", "2099-02-02");
        mvc.perform(matchingShow)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("natfu-live-concert")))
                .andExpect(jsonPath("$.items[0].startsAt").value("2099-02-01T17:00:00Z"));

        jdbc.update("UPDATE shows SET status = 'CANCELLED' WHERE show_id = 2");
        mvc.perform(matchingShow)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void rejectsUnsupportedTicketTypeAndInvalidDateRanges() throws Exception {
        mvc.perform(get("/api/events").param("ticketType", "paid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.ticketType").exists());

        mvc.perform(get("/api/events").param("from", "2026-11-12").param("to", "2026-11-10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc."));

        mvc.perform(get("/api/events").param("from", "2026-02-30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Ngày bắt đầu không hợp lệ."));
    }

    @Test
    void featuredSupportsTrueFalseAndPaginationWithUpcoming() throws Exception {
        mvc.perform(get("/api/events").param("featured", "true").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(7));

        mvc.perform(get("/api/events").param("featured", "false").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(7));

        mvc.perform(get("/api/events").param("featured", "true")
                        .param("upcoming", "true").param("size", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains(
                        "chay-bo-binh-minh-5k", "kich-dem-trang",
                        "natfu-live-concert", "workshop-nhiep-anh-duong-pho"
                )))
                .andExpect(jsonPath("$.total").value(7))
                .andExpect(jsonPath("$.hasMore").value(true));

        mvc.perform(get("/api/events").param("featured", "true")
                        .param("upcoming", "true").param("size", "4").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.total").value(7))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void upcomingExcludesPastAndCancelledShowsAndKeepsTicketFilters() throws Exception {
        mvc.perform(get("/api/events").param("upcoming", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(14))
                .andExpect(jsonPath("$.items.length()").value(8))
                .andExpect(jsonPath("$.items[0].slug").value("chay-bo-binh-minh-5k"));

        mvc.perform(get("/api/events").param("upcoming", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(14));

        mvc.perform(get("/api/events").param("upcoming", "true")
                        .param("featured", "true").param("ticketType", "free")
                        .param("city", "Hà Nội").param("category", "sports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("chay-bo-binh-minh-5k")))
                .andExpect(jsonPath("$.items[0].priceFrom").value(0));
    }

    @Test
    @Transactional
    void explicitDatesOverrideUpcomingForPastPublishedEvents() throws Exception {
        jdbc.update("""
                UPDATE shows SET start_time = TIMESTAMPTZ '2020-01-02 03:00:00+00',
                    end_time = TIMESTAMPTZ '2020-01-02 06:00:00+00'
                WHERE show_id = 19
                """);

        mvc.perform(get("/api/events").param("upcoming", "true")
                        .param("from", "2020-01-02").param("to", "2020-01-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("giai-dieu-mua-thu")));
    }

    @Test
    @Transactional
    void defaultSearchSelectsTheNextShowWhenTheFirstShowHasEnded() throws Exception {
        jdbc.update("""
                UPDATE shows SET start_time = CURRENT_TIMESTAMP - INTERVAL '1 day',
                    end_time = CURRENT_TIMESTAMP - INTERVAL '21 hours', status = 'COMPLETED'
                WHERE show_id = 1
                """);
        String nextShow = jdbc.queryForObject("""
                SELECT to_char(start_time AT TIME ZONE 'UTC',
                    'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') FROM shows WHERE show_id = 2
                """, String.class);

        mvc.perform(get("/api/events").param("q", "natfu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].startsAt").value(java.time.Instant.parse(nextShow).toString()));
    }

    @Test
    @Transactional
    void ongoingEventsRemainVisibleByDefaultButAreNotUpcoming() throws Exception {
        jdbc.update("""
                UPDATE events SET start_date = CURRENT_TIMESTAMP - INTERVAL '1 hour',
                    end_date = CURRENT_TIMESTAMP + INTERVAL '1 hour'
                WHERE event_id = 1
                """);
        jdbc.update("""
                UPDATE shows SET start_time = CURRENT_TIMESTAMP - INTERVAL '1 hour',
                    end_time = CURRENT_TIMESTAMP + INTERVAL '1 hour', status = 'ONGOING'
                WHERE event_id = 1 AND status <> 'CANCELLED'
                """);

        mvc.perform(get("/api/events").param("q", "natfu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].slug", contains("natfu-live-concert")));

        mvc.perform(get("/api/events").param("q", "natfu").param("upcoming", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    @Transactional
    void anEventEndingNowIsHiddenByDefaultButItsDetailsRemainAccessible() throws Exception {
        jdbc.update("""
                UPDATE events SET start_date = CURRENT_TIMESTAMP - INTERVAL '1 day',
                    end_date = CURRENT_TIMESTAMP
                WHERE event_id = 1
                """);

        mvc.perform(get("/api/events").param("q", "natfu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items").isEmpty());

        mvc.perform(get("/api/events/natfu-live-concert"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("natfu-live-concert"));
    }

    @Test
    void rejectsInvalidBooleanParameters() throws Exception {
        mvc.perform(get("/api/events").param("featured", "invalid"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/events").param("upcoming", "invalid"))
                .andExpect(status().isBadRequest());
    }
}
