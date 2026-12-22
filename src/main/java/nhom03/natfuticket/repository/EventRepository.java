package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;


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
                      AND (NOT :bookable OR (
                            t.sale_start_at <= CURRENT_TIMESTAMP
                            AND t.sale_end_at > CURRENT_TIMESTAMP
                            AND t.total_quantity - t.sold_quantity - t.reserved_quantity > 0
                      ))
                      AND CASE :ticketType
                            WHEN 'free' THEN t.price = 0
                            WHEN 'fee' THEN t.price > 0
                            ELSE TRUE
                          END
                ) prices
                WHERE e.status = 'PUBLISHED'
                  AND s.status <> 'CANCELLED'
                  AND (NOT :onlyActive
                       OR (e.end_date > CURRENT_TIMESTAMP AND s.end_time > CURRENT_TIMESTAMP))
                  AND (CAST(:featured AS boolean) IS NULL
                       OR e.is_featured = CAST(:featured AS boolean))
                  AND (:category = '' OR c.slug = :category)
                  AND (CAST(:fromTime AS timestamptz) IS NULL OR s.start_time >= CAST(:fromTime AS timestamptz))
                  AND (CAST(:untilTime AS timestamptz) IS NULL OR s.start_time < CAST(:untilTime AS timestamptz))
                  AND (NOT :bookable OR (s.status <> 'COMPLETED'
                       AND e.end_date > CURRENT_TIMESTAMP AND s.end_time > CURRENT_TIMESTAMP))
                  AND ((NOT :bookable AND :ticketType = '') OR prices.price_from IS NOT NULL)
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
            @Param("onlyActive") boolean onlyActive,
            @Param("bookable") boolean bookable,
            @Param("fromTime") Instant fromTime,
            @Param("untilTime") Instant untilTime,
            Pageable pageable
    );

    @Query("""
            SELECT e.eventId AS id, e.slug AS slug, e.title AS title,
                   intro.imageId AS descriptionImageId,
                   intro.imageUrl AS descriptionImageUrl,
                   intro.type AS descriptionImageType, e.thumbnailUrl AS thumbnailUrl,
                   e.startDate AS startDate, e.endDate AS endDate, e.status AS status,
                   c.categoryId AS categoryId, c.slug AS categorySlug, c.name AS categoryName,
                   o.userId AS organizerId, o.fullName AS organizerName,
                   avatar.imageUrl AS organizerAvatarUrl
            FROM Event e
            JOIN e.category c
            JOIN e.organizer o
            LEFT JOIN o.avatar avatar
            LEFT JOIN e.description intro
            WHERE e.slug = :slug AND e.status IN :statuses
            """)
    Optional<EventDetailRow> findDetailBySlug(
            @Param("slug") String slug,
            @Param("statuses") Collection<EventStatusEnum> statuses
    );

    @Query("""
            SELECT s.showId AS showId, s.showName AS showName,
                   s.startTime AS startTime, s.endTime AS endTime, s.status AS showStatus,
                   v.venueId AS venueId, v.name AS venueName, v.address AS address,
                   v.city AS city, v.latitude AS latitude, v.longitude AS longitude,
                   t.ticketTypeId AS ticketTypeId, t.name AS ticketName,
                   t.description AS ticketDescription, t.price AS price, t.colorCode AS colorCode,
                   t.totalQuantity AS totalQuantity, t.soldQuantity AS soldQuantity, t.reservedQuantity AS reservedQuantity,
                   t.maxPerOrder AS maxPerOrder, t.saleStartAt AS saleStartAt,
                   t.saleEndAt AS saleEndAt
            FROM Show s
            JOIN s.venue v
            LEFT JOIN s.ticketTypes t
            WHERE s.event.eventId = :eventId AND s.status <> :cancelledStatus
            ORDER BY s.startTime, s.showId, t.price, t.ticketTypeId
            """)
    List<ShowTicketRow> findDetailShows(
            @Param("eventId") Long eventId,
            @Param("cancelledStatus") ShowStatusEnum cancelledStatus
    );

    @Query(value = """
            SELECT zone_id AS "id", map_image_id AS "mapImageId", ticket_type_id AS "ticketTypeId",
                   CAST(shape AS text) AS shape
            FROM map_zones
            WHERE event_id = :eventId
            ORDER BY display_order, zone_id
            """, nativeQuery = true)
    List<MapZoneRow> findDetailMapZones(@Param("eventId") Long eventId);

    @Query("""
            SELECT i.imageId AS id, i.imageUrl AS url, i.type AS type
            FROM Image i
            WHERE i.event.eventId = :eventId AND i.type NOT IN :excludedTypes
            ORDER BY i.imageId
            """)
    List<ImageRow> findDetailImages(
            @Param("eventId") Long eventId,
            @Param("excludedTypes") Collection<ImageTypeEnum> excludedTypes
    );

    @Query("""
            SELECT e.eventId AS eventId, e.slug AS slug, e.title AS title,
                   e.thumbnailUrl AS thumbnailUrl, e.startDate AS startDate, e.endDate AS endDate,
                   e.status AS status, c.name AS categoryName, p.status AS payoutStatus,
                   e.createdAt AS createdAt, e.updatedAt AS updatedAt
            FROM Event e JOIN e.category c LEFT JOIN e.payout p
            WHERE e.organizer.userId = :organizerUserId
              AND (:status IS NULL OR e.status = :status)
            ORDER BY e.createdAt DESC, e.eventId DESC
            """)
    List<OrganizerEventRow> findByOrganizerAndStatus(
            @Param("organizerUserId") Long organizerUserId,
            @Param("status") EventStatusEnum status
    );

    interface OrganizerEventRow {
        Long getEventId();
        String getSlug();
        String getTitle();
        String getThumbnailUrl();
        Instant getStartDate();
        Instant getEndDate();
        EventStatusEnum getStatus();
        String getCategoryName();
        PayoutStatusEnum getPayoutStatus();
        Instant getCreatedAt();
        Instant getUpdatedAt();
    }

    interface EventDetailRow {
        Long getId();
        String getSlug();
        String getTitle();
        Long getDescriptionImageId();
        String getDescriptionImageUrl();
        ImageTypeEnum getDescriptionImageType();
        String getThumbnailUrl();
        Instant getStartDate();
        Instant getEndDate();
        EventStatusEnum getStatus();
        Integer getCategoryId();
        String getCategorySlug();
        String getCategoryName();
        Long getOrganizerId();
        String getOrganizerName();
        String getOrganizerAvatarUrl();
    }

    interface ShowTicketRow {
        Long getShowId();
        String getShowName();
        Instant getStartTime();
        Instant getEndTime();
        ShowStatusEnum getShowStatus();
        Long getVenueId();
        String getVenueName();
        String getAddress();
        String getCity();
        Double getLatitude();
        Double getLongitude();
        Long getTicketTypeId();
        String getTicketName();
        String getTicketDescription();
        BigDecimal getPrice();
        String getColorCode();
        Integer getTotalQuantity();
        Integer getSoldQuantity();
        Integer getReservedQuantity();
        Integer getMaxPerOrder();
        Instant getSaleStartAt();
        Instant getSaleEndAt();
    }

    interface MapZoneRow {
        Long getId();
        Long getMapImageId();
        Long getTicketTypeId();
        String getShape();
    }

    interface ImageRow {
        Long getId();
        String getUrl();
        ImageTypeEnum getType();
    }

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

    @Query(value = """
            SELECT event_id FROM events WHERE event_id=:eventId FOR SHARE
            """, nativeQuery = true)
    Long lockEvent(@Param("eventId") long eventId);

    @Query(value = """
            SELECT event_id FROM events WHERE event_id = :eventId FOR UPDATE
            """, nativeQuery = true)
    Long lockEventForUpdate(@Param("eventId") long eventId);

    @Query(value = """
            SELECT e.event_id
            FROM events e
            WHERE e.status = 'PUBLISHED'
              AND EXISTS (
                  SELECT 1 FROM shows s
                  WHERE s.event_id = e.event_id AND s.status <> 'CANCELLED'
              )
              AND (
                  SELECT MAX(s.end_time) FROM shows s
                  WHERE s.event_id = e.event_id AND s.status <> 'CANCELLED'
              ) <= :now
            ORDER BY e.event_id ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<Long> findEventIdsEligibleForCompletion(@Param("now") Instant now, @Param("limit") int limit);

    @Query(value = """
            SELECT event_id
            FROM events
            WHERE event_id = :eventId AND status = 'PUBLISHED'
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<Long> lockPublishedEventSkipLocked(@Param("eventId") Long eventId);
}
