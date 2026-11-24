package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Refund;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.List;

public interface RefundRepository extends JpaRepository<Refund, Long> {
    Optional<Refund> findByBusinessKey(String key);

    @Query(
            "select r from Refund r join fetch r.paymentReceipt p join fetch p.booking b join fetch"
                    + " b.user u join fetch u.account where r.refundId=:id")
    Optional<Refund> findWithReceipt(long id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    "UPDATE refunds SET status='PROCESSING',attempt_count=attempt_count+1 WHERE"
                        + " refund_id=:id AND attempt_count<3 AND status IN"
                        + " ('WAITING','NEEDS_REVIEW')",
            nativeQuery = true)
    int prepareAttempt(long id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    "UPDATE refunds SET"
                        + " status=:status,gateway_refund_id=COALESCE(:gatewayId,gateway_refund_id),last_error=:error,completed_at=CASE"
                        + " WHEN :status='SUCCEEDED' THEN clock_timestamp() ELSE completed_at END"
                        + " WHERE refund_id=:id",
            nativeQuery = true)
    int applyGatewayResult(long id, String status, String gatewayId, String error);

    @Query(
            value =
                    "SELECT refund_id FROM refunds WHERE status='PENDING' ORDER BY refund_id LIMIT 100",
            nativeQuery = true)
    List<Long> findPendingIds();

    @Query(
            value =
                    "SELECT refund_id FROM refunds WHERE status='WAITING' AND attempt_count<3"
                            + " ORDER BY refund_id LIMIT 100",
            nativeQuery = true)
    List<Long> findWaitingIds();

}
