package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.EventPaymentInfo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EventPaymentInfoRepository extends JpaRepository<EventPaymentInfo, Long> {

    Optional<EventPaymentInfo> findByEvent_EventId(Long eventId);

    @Query(
            value = "SELECT payment_info_id FROM event_payment_infos WHERE event_id = :eventId FOR UPDATE",
            nativeQuery = true)
    Optional<Long> lockByEventId(@Param("eventId") Long eventId);

    @Query(
            value = """
                    SELECT EXISTS(
                        SELECT 1
                        FROM event_payment_infos
                        WHERE event_id = :eventId
                          AND coalesce(trim(bank_name), '') <> ''
                          AND coalesce(trim(account_holder_name), '') <> ''
                          AND coalesce(account_number, '') ~ '^[0-9]{1,50}$'
                    )
                    """,
            nativeQuery = true)
    boolean hasValidPaymentInfo(@Param("eventId") Long eventId);

    @Query(
            value = """
                    SELECT event_id
                    FROM event_payment_infos
                    WHERE event_id IN (:eventIds)
                      AND coalesce(trim(bank_name), '') <> ''
                      AND coalesce(trim(account_holder_name), '') <> ''
                      AND coalesce(account_number, '') ~ '^[0-9]{1,50}$'
                    """,
            nativeQuery = true)
    List<Long> findEventIdsWithValidPaymentInfo(@Param("eventIds") Collection<Long> eventIds);

    @Modifying(flushAutomatically = true)
    @Query(
            value = "UPDATE event_payment_infos SET updated_at = :updatedAt WHERE payment_info_id = :paymentInfoId",
            nativeQuery = true)
    void touchUpdatedAt(@Param("paymentInfoId") Long paymentInfoId, @Param("updatedAt") Instant updatedAt);
}
