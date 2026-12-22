package nhom03.natfuticket.repository;

import jakarta.persistence.QueryHint;

import nhom03.natfuticket.entity.Payment;

import org.hibernate.jpa.HibernateHints;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

public interface AdminReportRepository extends Repository<Payment, Long> {
    interface Totals {
        BigDecimal getGrossAmount();

        BigDecimal getRefundedBookingAmount();

        long getSuccessfulPayments();
    }

    interface Daily extends Totals {
        String getDay();

        BigDecimal getPlatformRevenue();
    }

    interface SettlementTotals {
        BigDecimal getRecordedPlatformFees();

        BigDecimal getPaidOutAmount();
    }

    interface MethodTotals {
        String getMethod();

        BigDecimal getNetSales();

        long getTransactionCount();
    }

    interface EventTotals {
        Long getEventId();

        String getEventName();

        String getOrganizerName();

        String getEventStatus();

        long getTicketsSold();

        BigDecimal getNetGmv();

        BigDecimal getPlatformRevenue();

        BigDecimal getPaidToOrganizer();
    }

    interface TransactionRow {
        String getTransactionCode();

        String getBookingCode();

        String getPaymentMethod();

        Instant getPaymentTime();

        String getBookingStatus();

        BigDecimal getGrossAmount();

        BigDecimal getRefundedBookingAmount();
    }

    // Cùng một tập giao dịch và hai mốc ghi nhận đối soát cho KPI, biểu đồ và CSV.
    String PAYMENTS =
            """
            paid AS (
                SELECT p.payment_id, p.booking_id, p.transaction_code, p.payment_method,
                       p.payment_time, p.amount, b.booking_code, b.status AS booking_status,
                       CASE WHEN b.status = 'REFUNDED' THEN p.amount ELSE 0 END AS refunded
                FROM payments p JOIN bookings b ON b.booking_id = p.booking_id
                WHERE p.status = 'SUCCESS'
                  AND p.payment_time >= :fromTime AND p.payment_time < :untilTime
            )
            """;

    String FEES =
            """
            fees AS (
                SELECT event_id, created_at, platform_fee FROM payouts
                WHERE status <> 'REJECTED'
                  AND created_at >= :fromTime AND created_at < :untilTime
            )
            """;

    String TRANSFERS =
            """
            transfers AS (
                SELECT event_id, net_amount FROM payouts
                WHERE status = 'COMPLETED'
                  AND transferred_at >= :fromTime AND transferred_at < :untilTime
            )
            """;

    @Query(
            value =
                    "WITH "
                            + PAYMENTS
                            + """
                            SELECT COALESCE(SUM(amount), 0) AS "grossAmount",
                                   COALESCE(SUM(refunded), 0) AS "refundedBookingAmount",
                                   COUNT(*) AS "successfulPayments"
                            FROM paid
                            """,
            nativeQuery = true)
    Totals totals(@Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @Query(
            value =
                    "WITH "
                            + PAYMENTS
                            + ", "
                            + FEES
                            + """
SELECT to_char(entry_time AT TIME ZONE :zone, 'YYYY-MM-DD') AS "day",
       SUM(amount) AS "grossAmount", SUM(refunded) AS "refundedBookingAmount",
       COUNT(payment_id) AS "successfulPayments", SUM(fee) AS "platformRevenue"
FROM (
    SELECT payment_time AS entry_time, payment_id, amount, refunded, 0 AS fee FROM paid
    UNION ALL
    SELECT created_at, NULL, 0, 0, platform_fee FROM fees
) entries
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
                    "WITH "
                            + FEES
                            + ", "
                            + TRANSFERS
                            + """
SELECT (SELECT COALESCE(SUM(platform_fee), 0) FROM fees) AS "recordedPlatformFees",
       (SELECT COALESCE(SUM(net_amount), 0) FROM transfers) AS "paidOutAmount"
""",
            nativeQuery = true)
    SettlementTotals settlements(
            @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @Query(
            value =
                    "WITH "
                            + PAYMENTS
                            + """
                            SELECT payment_method AS "method", SUM(amount - refunded) AS "netSales",
                                   COUNT(*) AS "transactionCount"
                            FROM paid GROUP BY payment_method ORDER BY payment_method
                            """,
            nativeQuery = true)
    List<MethodTotals> paymentMethods(
            @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    // Mỗi đơn thuộc một suất diễn. Gom thanh toán và vé riêng trước khi cộng theo sự kiện.
    @Query(
            value =
                    "WITH "
                            + PAYMENTS
                            + ", "
                            + FEES
                            + ", "
                            + TRANSFERS
                            + """
, paid_bookings AS (
    SELECT booking_id, booking_status, SUM(amount - refunded) AS net_gmv
    FROM paid GROUP BY booking_id, booking_status
), booking_tickets AS (
    SELECT b.booking_id, s.event_id, b.net_gmv,
           SUM(CASE WHEN b.booking_status = 'CONFIRMED' THEN d.quantity ELSE 0 END) AS sold
    FROM paid_bookings b
    JOIN booking_details d ON d.booking_id = b.booking_id
    JOIN ticket_types t ON t.ticket_type_id = d.ticket_type_id
    JOIN shows s ON s.show_id = t.show_id
    GROUP BY b.booking_id, s.event_id, b.net_gmv
), event_sales AS (
    SELECT event_id, SUM(sold) AS sold, SUM(net_gmv) AS net_gmv
    FROM booking_tickets GROUP BY event_id
), period_events AS (
    SELECT event_id FROM event_sales
    UNION SELECT event_id FROM fees
    UNION SELECT event_id FROM transfers
)
SELECT e.event_id AS "eventId", e.title AS "eventName", u.full_name AS "organizerName",
       e.status AS "eventStatus", COALESCE(sales.sold, 0) AS "ticketsSold",
       COALESCE(sales.net_gmv, 0) AS "netGmv",
       COALESCE(f.platform_fee, 0) AS "platformRevenue",
       COALESCE(t.net_amount, 0) AS "paidToOrganizer"
FROM period_events pe
JOIN events e ON e.event_id = pe.event_id
JOIN users u ON u.user_id = e.organizer_id
LEFT JOIN event_sales sales ON sales.event_id = pe.event_id
LEFT JOIN (SELECT event_id, SUM(platform_fee) AS platform_fee FROM fees GROUP BY event_id) f
    ON f.event_id = pe.event_id
LEFT JOIN (SELECT event_id, SUM(net_amount) AS net_amount FROM transfers GROUP BY event_id) t
    ON t.event_id = pe.event_id
ORDER BY "netGmv" DESC, e.event_id
""",
            nativeQuery = true)
    List<EventTotals> eventReconciliations(
            @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);

    @QueryHints(@QueryHint(name = HibernateHints.HINT_FETCH_SIZE, value = "500"))
    @Query(
            value =
                    "WITH "
                            + PAYMENTS
                            + """
SELECT transaction_code AS "transactionCode", booking_code AS "bookingCode",
       payment_method AS "paymentMethod", payment_time AS "paymentTime",
       booking_status AS "bookingStatus", amount AS "grossAmount",
       refunded AS "refundedBookingAmount"
FROM paid ORDER BY payment_time, payment_id
""",
            nativeQuery = true)
    Stream<TransactionRow> transactions(
            @Param("fromTime") Instant fromTime, @Param("untilTime") Instant untilTime);
}
