package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payout;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PayoutRepository extends JpaRepository<Payout, Long> {

    Optional<Payout> findByEvent_EventId(Long eventId);

    @Query(value = "SELECT * FROM payouts WHERE event_id = :eventId FOR UPDATE", nativeQuery = true)
    Optional<Payout> lockByEventId(@Param("eventId") Long eventId);

    boolean existsByEvent_EventIdAndStatusNot(Long eventId, PayoutStatusEnum status);
}
