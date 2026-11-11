package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Event;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;

public interface EventRepository extends JpaRepository<Event, Long> {

    String MATCHED_EVENTS = """
            WITH matched_events AS (
                SELECT DISTINCT ON (e.event_id)
                       e.event_id, e.slug, e.title, e.thumbnail_url,
                       c.slug AS category_slug, c.name AS category_name,
                       s.start_time, v.name AS venue_name, v.city,
                       prices.price_from
                FROM events e
                JOIN categories c ON c.category_id = e.category_id
                JOIN shows s ON s.event_id = e.event_id
                JOIN venues v ON v.venue_id = s.venue_id
                CROSS JOIN LATERAL (
                    SELECT MIN(t.price) AS price_from
                    FROM ticket_types t
                    WHERE t.show_id = s.show_id
                      AND CASE :ticketType
                            WHEN 'free' THEN t.price = 0
                            WHEN 'fee' THEN t.price > 0
                            ELSE TRUE
                          END
                ) prices
                WHERE e.status = 'PUBLISHED'
                  AND s.status <> 'CANCELLED'
                  AND (CAST(:featured AS boolean) IS NULL
                       OR e.is_featured = CAST(:featured AS boolean))
                  AND (:category = '' OR c.slug = :category)
                  AND (CAST(:fromTime AS timestamptz) IS NULL OR s.start_time >= CAST(:fromTime AS timestamptz))
                  AND (CAST(:untilTime AS timestamptz) IS NULL OR s.start_time < CAST(:untilTime AS timestamptz))
                  AND (:ticketType = '' OR prices.price_from IS NOT NULL)
                  AND NOT EXISTS (
                      SELECT 1
                      FROM unnest(string_to_array(:q, ' ')) AS keyword(term)
                      WHERE strpos(
                          lower(translate(regexp_replace(
                              normalize(e.title, NFD) COLLATE "C",
                              U&'[\\0300-\\036F]', '', 'g'
                          ), 'đĐ', 'dD')),
                          keyword.term
                      ) = 0
                  )
                  AND (:city = '' OR regexp_replace(
                      trim(regexp_replace(
                          lower(translate(regexp_replace(
                              normalize(v.city, NFD) COLLATE "C",
                              U&'[\\0300-\\036F]', '', 'g'
                          ), 'đĐ', 'dD')),
                          '[[:space:]]+', ' ', 'g'
                      )),
                      '^(thanh pho |tinh |tp[.] *|tp )', ''
                  ) = :city)
                ORDER BY e.event_id, s.start_time, s.show_id
            )
            """;

    @Query(
            value = MATCHED_EVENTS + """
                    SELECT event_id AS "id",
                           slug,
                           title,
                           thumbnail_url AS "thumbnailUrl",
                           category_slug AS "categorySlug",
                           category_name AS "categoryName",
                           to_char(start_time AT TIME ZONE 'UTC',
                                   'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "startsAt",
                           venue_name AS "venueName",
                           city,
                           price_from AS "priceFrom"
                    FROM matched_events
                    ORDER BY start_time, event_id
                    """,
            countQuery = MATCHED_EVENTS + "SELECT COUNT(*) FROM matched_events",
            nativeQuery = true
    )
    Page<EventRow> search(
            @Param("q") String q,
            @Param("city") String city,
            @Param("category") String category,
            @Param("ticketType") String ticketType,
            @Param("featured") Boolean featured,
            @Param("fromTime") Instant fromTime,
            @Param("untilTime") Instant untilTime,
            Pageable pageable
    );

    interface EventRow {
        Long getId();
        String getSlug();
        String getTitle();
        String getThumbnailUrl();
        String getCategorySlug();
        String getCategoryName();
        String getStartsAt();
        String getVenueName();
        String getCity();
        BigDecimal getPriceFrom();
    }
}
