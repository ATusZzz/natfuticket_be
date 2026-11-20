package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payment;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.util.List;
import java.util.Optional;

public interface TransactionHistoryRepository extends Repository<Payment, Long> {
    String SOURCE =
            """
WITH transactions AS (
SELECT p.booking_id,p.transaction_code,p.gateway_transaction_id,p.payment_method AS method,p.amount,p.payment_time AS paid_at,p.status,NULL::varchar AS reason
FROM payments p
UNION ALL
SELECT r.booking_id,'RCPT'||r.receipt_id,r.provider_transaction_id,r.provider,r.amount,r.paid_at,
CASE WHEN r.status='REVIEW_REQUIRED' THEN 'REVIEW_REQUIRED' ELSE 'FAILED' END,r.review_reason
FROM payment_receipts r WHERE r.payment_id IS NULL AND r.booking_id IS NOT NULL
)
""";
    String FROM =
            """
FROM transactions x JOIN bookings b ON b.booking_id=x.booking_id JOIN users u ON u.user_id=b.user_id
JOIN LATERAL(SELECT t.show_id FROM booking_details d JOIN ticket_types t USING(ticket_type_id) WHERE d.booking_id=b.booking_id ORDER BY d.booking_detail_id LIMIT 1) chosen ON true
JOIN shows s ON s.show_id=chosen.show_id JOIN events e ON e.event_id=s.event_id
WHERE u.account_id=:accountId
""";
    String COLUMNS =
            """
SELECT x.transaction_code AS "transactionCode",x.gateway_transaction_id AS "gatewayTransactionId",b.booking_code AS "bookingCode",
e.title AS "eventTitle",x.method,x.amount,to_char(x.paid_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "paidAt",
x.status,x.reason,b.booking_id AS "bookingId",b.email_status AS "emailStatus"
""";

    @Query(
            value =
                    SOURCE
                            + COLUMNS
                            + FROM
                            + " AND (:status='' OR x.status=:status) ORDER BY x.paid_at DESC NULLS"
                            + " LAST,x.transaction_code DESC LIMIT :size OFFSET :offset",
            nativeQuery = true)
    List<TransactionHistoryRow> findHistoryRows(
            long accountId, String status, int size, long offset);

    @Query(
            value = SOURCE + "SELECT count(*) " + FROM + " AND (:status='' OR x.status=:status)",
            nativeQuery = true)
    long countHistory(long accountId, String status);

    @Query(value = SOURCE + COLUMNS + FROM + " AND x.transaction_code=:code", nativeQuery = true)
    Optional<TransactionDetailRow> findDetailRow(long accountId, String code);

    @Query(
            value =
                    """
SELECT COALESCE(f.gateway_refund_id,'REFUND-'||f.refund_id) AS "refundCode",f.amount,f.reason,f.status,
to_char(f.completed_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "completedAt"
FROM refunds f JOIN payment_receipts r USING(receipt_id) LEFT JOIN payments p ON p.payment_id=r.payment_id
JOIN bookings b ON b.booking_id=r.booking_id JOIN users u ON u.user_id=b.user_id
WHERE u.account_id=:accountId AND (p.transaction_code=:code OR 'RCPT'||r.receipt_id=:code) ORDER BY f.refund_id
""",
            nativeQuery = true)
    List<RefundSummaryRow> findRefundRows(long accountId, String code);
}
