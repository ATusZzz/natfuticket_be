package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.TicketType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TicketTypeRepository extends JpaRepository<TicketType, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM TicketType t
            WHERE t.show.showId IN (SELECT s.showId FROM Show s WHERE s.event.eventId = :eventId)
            """)
    void deleteAllByEventId(@Param("eventId") Long eventId);
}
