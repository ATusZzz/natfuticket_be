package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;

import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.enums.EventStatusEnum;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AdminEventRepository
        extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM Event e WHERE e.eventId = :id")
    Optional<Event> findForUpdate(@Param("id") Long id);

    long countByStatus(EventStatusEnum status);
}
