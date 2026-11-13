package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.enums.ShowStatusEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

public interface ShowRepository extends JpaRepository<Show, Long> {

    @Query("SELECT s.venue.venueId FROM Show s WHERE s.event.eventId = :eventId ORDER BY s.showId")
    List<Long> findVenueIdsByEventId(@Param("eventId") Long eventId);

    @Query("SELECT s FROM Show s WHERE s.event.eventId = :eventId ORDER BY s.startTime ASC, s.showId ASC")
    List<Show> findAllByEventId(@Param("eventId") Long eventId);

    @Query("""
            SELECT s.event.eventId AS eventId,
                   s.showId AS showId,
                   s.status AS showStatus,
                   v.name AS venueName,
                   v.city AS city,
                   COALESCE(SUM(t.totalQuantity), 0) AS totalTickets,
                   COALESCE(SUM(t.soldQuantity), 0) AS soldTickets,
                   COALESCE(SUM(t.price * t.soldQuantity), 0) AS revenue
            FROM Show s
            JOIN s.venue v
            LEFT JOIN s.ticketTypes t
            WHERE s.event.eventId IN :eventIds
            GROUP BY s.event.eventId, s.showId, s.status, s.startTime, v.name, v.city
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
        String getVenueName();
        String getCity();
        Long getTotalTickets();
        Long getSoldTickets();
        BigDecimal getRevenue();
    }
}
