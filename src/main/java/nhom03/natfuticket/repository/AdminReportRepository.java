package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payment;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface AdminReportRepository extends Repository<Payment, Long> {
    interface Totals {
        BigDecimal getGrossAmount();

        BigDecimal getRefundedBookingAmount();

        long getSuccessfulPayments();
    }

    interface Daily extends Totals {
        String getDay();
    }

    interface SettlementTotals {
        BigDecimal getRecordedPlatformFees();

        BigDecimal getPaidOutAmount();
    }

    @Query(
            value =
                    """
SELECT COALESCE(SUM(p.amount), 0) AS "grossAmount",
       COALESCE(SUM(CASE WHEN b.status = 'REFUNDED' THEN p.amount ELSE 0 END), 0) AS "refundedBookingAmount",
       COUNT(*) AS "successfulPayments"
FROM payments p JOIN bookings b ON b.booking_id = p.booking_id
WHERE p.status = 'SUCCESS' AND p.payment_time >= :fromTime AND p.payment_time < :untilTime
""",
            nativeQuery = true)
    Totals totals(@Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @Query(
            value =
                    """
SELECT to_char(p.payment_time AT TIME ZONE :zone, 'YYYY-MM-DD') AS "day",
       COALESCE(SUM(p.amount), 0) AS "grossAmount",
       COALESCE(SUM(CASE WHEN b.status = 'REFUNDED' THEN p.amount ELSE 0 END), 0) AS "refundedBookingAmount",
       COUNT(*) AS "successfulPayments"
FROM payments p JOIN bookings b ON b.booking_id = p.booking_id
WHERE p.status = 'SUCCESS' AND p.payment_time >= :fromTime AND p.payment_time < :untilTime
GROUP BY 1 ORDER BY 1
""",
            nativeQuery = true)
    List<Daily> daily(
            @Param("fromTime") Instant fromTime,
            @Param("untilTime") Instant untilTime,
            @Param("zone") String zone);

    // EXISTS counts each booking detail once, even when a booking has multiple payment attempts.
    @Query(
            value =
                    """
SELECT COALESCE(SUM(d.quantity), 0) FROM booking_details d
JOIN bookings b ON b.booking_id = d.booking_id
WHERE b.status = 'CONFIRMED' AND EXISTS (
    SELECT 1 FROM payments p WHERE p.booking_id = b.booking_id
    AND p.status = 'SUCCESS' AND p.payment_time >= :fromTime AND p.payment_time < :untilTime)
""",
            nativeQuery = true)
    long tickets(@Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @Query(
            value =
                    """
SELECT (SELECT COALESCE(SUM(platform_fee), 0) FROM payouts
        WHERE status <> 'REJECTED' AND created_at >= :fromTime AND created_at < :untilTime) AS "recordedPlatformFees",
       (SELECT COALESCE(SUM(net_amount), 0) FROM payouts
        WHERE status = 'COMPLETED' AND transferred_at >= :fromTime AND transferred_at < :untilTime) AS "paidOutAmount"
""",
            nativeQuery = true)
    SettlementTotals settlements(
            @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);
}
