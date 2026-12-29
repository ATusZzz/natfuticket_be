package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.enums.ShowStatusEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

import java.util.Optional;

public interface ShowRepository extends JpaRepository<Show, Long> {

    @Query("SELECT s.venue.venueId FROM Show s WHERE s.event.eventId = :eventId ORDER BY s.showId")
    List<Long> findVenueIdsByEventId(@Param("eventId") Long eventId);

    @Query("SELECT s FROM Show s WHERE s.event.eventId = :eventId ORDER BY s.startTime ASC, s.showId ASC")
    List<Show> findAllByEventId(@Param("eventId") Long eventId);

    @Query("""
            SELECT s.event.eventId AS eventId,
                   s.showId AS showId,
                   s.status AS showStatus,
                   s.startTime AS startTime,
                   s.endTime AS endTime,
                   v.name AS venueName,
                   v.city AS city,
                   COALESCE(SUM(t.totalQuantity), 0) AS totalTickets,
                   COALESCE(SUM(t.soldQuantity), 0) AS soldTickets,
                   COALESCE(SUM(t.price * t.soldQuantity), 0) AS revenue
            FROM Show s
            JOIN s.venue v
            LEFT JOIN s.ticketTypes t
            WHERE s.event.eventId IN :eventIds
            GROUP BY s.event.eventId, s.showId, s.status, s.startTime, s.endTime, v.name, v.city
            ORDER BY s.event.eventId, s.startTime ASC, s.showId ASC
            """)
    List<OrganizerShowSummaryRow> findSummariesByEventIds(@Param("eventIds") Collection<Long> eventIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Show s WHERE s.event.eventId = :eventId")
    void deleteAllByEventId(@Param("eventId") Long eventId);

    interface OrganizerShowSummaryRow {
        Long getEventId();
        Long getShowId();
        ShowStatusEnum getShowStatus();
        Instant getStartTime();
        Instant getEndTime();
        String getVenueName();
        String getCity();
        Long getTotalTickets();
        Long getSoldTickets();
        BigDecimal getRevenue();
    }

    @Query(value = """
            SELECT event_id FROM shows WHERE show_id=:showId
            """, nativeQuery = true)
    Optional<Long> findEventId(@Param("showId") long showId);

    @Query(value = """
            SELECT s.show_id AS "id",s.event_id AS "eventId",e.status AS "eventStatus",to_char(e.end_date AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "eventEnd",s.status,to_char(s.end_time AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "end"
            FROM shows s JOIN events e ON e.event_id=s.event_id WHERE s.show_id=:showId FOR SHARE OF s
            """, nativeQuery = true)
    Optional<BookingShowRow> findShowRow(@Param("showId") long showId);

    @Query(value = """
            SELECT MAX(s.end_time)
            FROM shows s
            WHERE s.event_id = :eventId AND s.status <> 'CANCELLED'
            """, nativeQuery = true)
    Instant findLastActiveShowEndTime(@Param("eventId") Long eventId);

    @Query(value = """
            SELECT s.event_id AS "eventId", MAX(s.end_time) AS "endedAt"
            FROM shows s
            WHERE s.event_id IN (:eventIds) AND s.status <> 'CANCELLED'
            GROUP BY s.event_id
            """, nativeQuery = true)
    List<EventLastShowEndRow> findLastActiveShowEndTimes(@Param("eventIds") Collection<Long> eventIds);

    interface EventLastShowEndRow {
        Long getEventId();
        Instant getEndedAt();
    }
}
