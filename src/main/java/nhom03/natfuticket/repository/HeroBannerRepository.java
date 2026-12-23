package nhom03.natfuticket.repository;

import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.HeroEventResponse;
import nhom03.natfuticket.dto.response.HeroSelectionResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class HeroBannerRepository {
    // A working event details link also identifies the selection in the existing banners table.
    public static final String LINK_PREFIX = "/chi-tiet-su-kien?heroEvent=";
    private static final String UPCOMING = """
            SELECT e.event_id, e.title,
                   COALESCE(
                       (SELECT i.image_url FROM images i
                        WHERE i.event_id = e.event_id AND i.type = 'BANNER'
                          AND i.image_url ~* '^https://[^/@[:space:]]+/[^[:space:]]+$'
                        ORDER BY i.image_id DESC LIMIT 1),
                       e.thumbnail_url
                   ) AS image_url,
                   MIN(s.start_time) AS next_show
            FROM events e JOIN shows s ON s.event_id = e.event_id
            WHERE e.status = 'PUBLISHED' AND s.status = 'SCHEDULED' AND s.start_time > CURRENT_TIMESTAMP
            GROUP BY e.event_id
            """;
    private static final String SELECTIONS = """
            FROM banners b
            LEFT JOIN events e ON split_part(b.target_url, '&', 1) = concat(:prefix, CAST(e.event_id AS text))
            LEFT JOIN upcoming u ON u.event_id = e.event_id
            WHERE b.enabled AND starts_with(b.target_url, :prefix)
            """;
    private final JdbcClient jdbc;

    public Page<HeroEventResponse> upcoming(String query, Pageable page) {
        String filtered = " FROM (" + UPCOMING + ") u WHERE strpos(lower(u.title), lower(:q)) > 0";
        long total = jdbc.sql("SELECT count(*)" + filtered).param("q", query).query(Long.class).single();
        List<HeroEventResponse> items = jdbc.sql("SELECT *" + filtered
                        + " ORDER BY next_show, event_id LIMIT :size OFFSET :offset")
                .param("q", query).param("size", page.getPageSize()).param("offset", page.getOffset())
                .query(HeroEventResponse.class).list();
        return new PageImpl<>(items, page, total);
    }

    public Optional<HeroEventResponse> upcoming(long eventId) {
        return jdbc.sql("SELECT * FROM (" + UPCOMING + ") u WHERE event_id = :id")
                .param("id", eventId).query(HeroEventResponse.class).optional();
    }

    public List<HeroSelectionResponse> selected() {
        return jdbc.sql("WITH upcoming AS (" + UPCOMING + ") SELECT b.banner_id AS id, e.event_id, "
                        + "b.title, COALESCE(u.image_url, b.image_url) AS image_url, "
                        + "(u.event_id IS NOT NULL) AS visible " + SELECTIONS
                        + " ORDER BY b.sort_order, b.banner_id")
                .param("prefix", LINK_PREFIX).query(HeroSelectionResponse.class).list();
    }

    public List<PublicBannerResponse> visible() {
        return jdbc.sql("WITH upcoming AS (" + UPCOMING + ") SELECT b.banner_id AS id, b.title, "
                        + "u.image_url, b.target_url " + SELECTIONS
                        + " AND u.event_id IS NOT NULL ORDER BY b.sort_order, b.banner_id")
                .param("prefix", LINK_PREFIX).query(PublicBannerResponse.class).list();
    }

    // Fall back to the nearest published event without creating a saved selection.
    public List<PublicBannerResponse> fallback() {
        return jdbc.sql("SELECT u.event_id AS id, u.title, u.image_url, "
                        + "concat('/chi-tiet-su-kien?slug=', e.slug) AS target_url "
                        + "FROM (" + UPCOMING + ") u JOIN events e ON e.event_id = u.event_id "
                        + "WHERE u.image_url ~* '^https://[^/@[:space:]]+/' "
                        + "ORDER BY u.next_show, e.event_id LIMIT 1")
                .query(PublicBannerResponse.class).list();
    }

    // Serialize selection mutations across application instances.
    public void lockSelection() {
        jdbc.sql("SELECT pg_advisory_xact_lock(74716, 1)").query((rs, row) -> true).single();
    }
}
