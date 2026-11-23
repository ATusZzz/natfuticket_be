package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.List;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    @Query(
            "select b from Booking b join fetch b.user u join fetch u.account where"
                + " b.bookingCode=:code and u.account.accountId=:accountId")
    Optional<Booking> findOwnedBooking(long accountId, String code);

    @Query("select b.user.account.accountId from Booking b where b.bookingId=:id")
    long findAccountId(long id);

    @Query(
            value = "SELECT b.* FROM bookings b WHERE payment_code=:code FOR UPDATE",
            nativeQuery = true)
    Optional<Booking> findForPayment(String code);

    @Query(
            "select d.ticketType.show.event.eventId from BookingDetail d where"
                + " d.booking.bookingId=:id order by d.bookingDetailId")
    List<Long> findEventIds(long id);

    @Query(
            value = "SELECT b.booking_id FROM bookings b WHERE payment_code=:code",
            nativeQuery = true)
    Optional<Long> findIdByPaymentCode(String code);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value =
                    "UPDATE bookings SET payment_code=:paymentCode WHERE booking_id=:id AND"
                        + " payment_code IS NULL",
            nativeQuery = true)
    int assignPaymentCode(long id, String paymentCode);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(
            value =
                    "UPDATE bookings SET"
                        + " email_status='SENDING',email_last_attempt_at=clock_timestamp(),email_last_error=NULL,email_failure_step=NULL"
                        + " WHERE booking_id=:id AND email_status<>'SENDING' AND"
                        + " (email_last_attempt_at IS NULL OR"
                        + " email_last_attempt_at<clock_timestamp()-interval '60 seconds')",
            nativeQuery = true)
    int claimEmail(long id);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(
            value =
                    "UPDATE bookings SET"
                        + " email_status=:status,email_failure_step=:step,email_last_error=:error,email_sent_at=CASE"
                        + " WHEN :status='SENT' THEN clock_timestamp() ELSE email_sent_at END WHERE"
                        + " booking_id=:id",
            nativeQuery = true)
    int saveEmailResult(long id, String status, String step, String error);

    @Transactional(readOnly = true)
    @Query(
            "select b from Booking b join fetch b.user u join fetch u.account join fetch b.details"
                + " d join fetch d.ticketType t join fetch t.show s join fetch s.event join fetch"
                + " s.venue where b.bookingId=:id")
    Optional<Booking> findForReceipt(long id);

    String BOOKING_VIEW = """
            SELECT b.booking_code AS "bookingCode",
                   b.status AS "status",
                   b.cancel_reason AS "cancelReason",
                   to_char(b.cancelled_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "cancelledAt",
                   to_char(b.booking_date AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "bookingDate",
                   to_char(b.expires_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "expiresAt",
                   to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "serverTime",
                   e.title AS "eventTitle",
                   e.slug AS "eventSlug",
                   e.thumbnail_url AS "thumbnailUrl",
                   s.show_id AS "showId",
                   s.show_name AS "showName",
                   to_char(s.start_time AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "startsAt",
                   v.name AS "venueName",
                   b.contact_name AS "contactName",
                   b.contact_email AS "contactEmail",
                   b.contact_phone AS "contactPhone",
                   b.subtotal AS "subtotal",
                   b.platform_fee_percent AS "platformFeePercent",
                   b.platform_fee_amount AS "platformFeeAmount",
                   b.total_amount AS "totalAmount"
            FROM bookings b
            JOIN LATERAL (SELECT t.show_id FROM booking_details d JOIN ticket_types t USING(ticket_type_id)
                          WHERE d.booking_id=b.booking_id ORDER BY d.booking_detail_id LIMIT 1) chosen ON true
            JOIN shows s ON s.show_id=chosen.show_id JOIN events e ON e.event_id=s.event_id
            JOIN venues v ON v.venue_id=s.venue_id
            """;

    @Query(value =
                    """
            SELECT to_char(clock_timestamp() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"')
""", nativeQuery = true)
    String databaseTime();

    @Query(value =
                    """
            SELECT set_config('lock_timeout','3s',true)
                    """, nativeQuery = true)
    String setLockTimeout();

    @Query(value =
                    """
            SELECT booking_id AS "id",user_id AS "userId",booking_code AS "code",status,request_hash AS "requestHash",to_char(expires_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "expiresAt" FROM bookings WHERE user_id=:userId AND idempotency_key=:key
""", nativeQuery = true)
    Optional<BookingOrderRow> findKeyRow(@Param("userId") long userId, @Param("key") String key);

    @Query(value =
                    """
            SELECT booking_id AS "id",user_id AS "userId",booking_code AS "code",status,request_hash AS "requestHash",to_char(expires_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "expiresAt" FROM bookings WHERE user_id=:userId AND status='PENDING' FOR UPDATE
""", nativeQuery = true)
    Optional<BookingOrderRow> findPendingRow(@Param("userId") long userId);

    @Query(value =
                    """
            SELECT booking_id AS "id",user_id AS "userId",booking_code AS "code",status,request_hash AS "requestHash",to_char(expires_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "expiresAt" FROM bookings WHERE user_id=:userId AND booking_code=:code FOR UPDATE
""", nativeQuery = true)
    Optional<BookingOrderRow> findOwnedRow(@Param("userId") long userId, @Param("code") String code);

    @Query(value =
                    """
            INSERT INTO bookings(user_id,booking_code,idempotency_key,request_hash,contact_name,contact_email,contact_phone,booking_date,expires_at,status,subtotal,platform_fee_percent,platform_fee_amount,total_amount)
            VALUES (:userId,:code,:key,:hash,:name,:email,:phone,:created,:expires,'PENDING',:subtotal,:percent,:fee,:subtotal+:fee) RETURNING booking_id
""", nativeQuery = true)
    long insert(@Param("userId") long userId, @Param("code") String code, @Param("key") String key, @Param("hash") String hash, @Param("name") String name, @Param("email") String email, @Param("phone") String phone, @Param("created") Instant created, @Param("expires") Instant expires, @Param("subtotal") BigDecimal subtotal, @Param("percent") BigDecimal percent, @Param("fee") BigDecimal fee);

    @Modifying
    @Query(value =
                    """
            UPDATE bookings SET status='CANCELLED',cancel_reason=:reason,cancelled_at=:time WHERE booking_id=:id
""", nativeQuery = true)
    int cancelOrder(@Param("id") long id, @Param("reason") String reason, @Param("time") Instant time);

    @Modifying
    @Query(
            value =
                    "UPDATE bookings SET status='REFUNDED',cancel_reason='EVENT_CANCELLED',"
                            + " cancelled_at=clock_timestamp() WHERE booking_id=:id"
                            + " AND status='CONFIRMED'",
            nativeQuery = true)
    int markRefundedForCancelledEvent(@Param("id") long id);

    @Query(value =
                    """
            SELECT u.account_id AS "accountId",b.booking_code AS "code" FROM bookings b JOIN users u ON u.user_id=b.user_id
            WHERE b.status='PENDING' AND b.expires_at<=statement_timestamp() ORDER BY b.expires_at,b.booking_id LIMIT 100
""", nativeQuery = true)
    List<BookingExpiringRow> findExpiringRows();

    @Query(value = BOOKING_VIEW + """
            WHERE b.user_id=:userId AND (:status='' OR b.status=:status) ORDER BY b.booking_date DESC,b.booking_id DESC LIMIT :size OFFSET :offset
""", nativeQuery = true)
    List<BookingDetailRow> findSummaryRows(@Param("userId") long userId, @Param("status") String status, @Param("size") int size, @Param("offset") long offset);

    @Query(value = BOOKING_VIEW + """
            WHERE b.user_id=:userId AND b.booking_code=:code
                              """, nativeQuery = true)
    Optional<BookingDetailRow> findDetailRow(@Param("userId") long userId, @Param("code") String code);

    @Query(value =
                    """
            SELECT count(*) FROM bookings WHERE user_id=:userId AND (:status='' OR status=:status)
""", nativeQuery = true)
    long count(@Param("userId") long userId, @Param("status") String status);

    @Query(value =
                    """
SELECT p.transaction_code AS "transactionCode",p.payment_method AS "method",p.status,p.amount,to_char(p.payment_time AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS "paidAt",
r.review_reason AS reason,f.status AS "refundStatus",f.amount AS "refundAmount"
FROM payments p JOIN bookings b USING(booking_id) LEFT JOIN payment_receipts r ON r.payment_id=p.payment_id LEFT JOIN refunds f ON f.receipt_id=r.receipt_id
WHERE b.user_id=:userId AND b.booking_code=:code
UNION ALL
SELECT 'RCPT'||r.receipt_id,r.provider,r.status,r.amount,to_char(r.paid_at AT TIME ZONE 'UTC','YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),r.review_reason,f.status,f.amount
FROM payment_receipts r JOIN bookings b USING(booking_id) LEFT JOIN refunds f USING(receipt_id)
WHERE r.payment_id IS NULL AND b.user_id=:userId AND b.booking_code=:code
""", nativeQuery = true)
    List<BookingPaymentRow> findPaymentRows(@Param("userId") long userId, @Param("code") String code);
}
