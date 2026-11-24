package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.PaymentReceipt;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.List;

public interface PaymentReceiptRepository extends JpaRepository<PaymentReceipt, Long> {
    @Query("select r.bankReference from PaymentReceipt r where r.payment.paymentId=:paymentId")
    Optional<String> findBankReferenceByPaymentId(long paymentId);

    @Query(
            value =
                    """
INSERT INTO payment_receipts(provider,provider_transaction_id,bank_reference,bank_account_id,account_number,payment_code,amount,paid_at,status,raw_payload,received_at)
VALUES (:provider,:transactionId,:reference,:bankAccount,:account,:code,:amount,:paidAt,'RECEIVED',:raw,clock_timestamp())
ON CONFLICT(provider,account_number,provider_transaction_id) DO NOTHING RETURNING receipt_id
""",
            nativeQuery = true)
    Long register(
            String provider,
            String transactionId,
            String reference,
            String bankAccount,
            String account,
            String code,
            BigDecimal amount,
            Instant paidAt,
            String raw);

    @Query(
            "select r from PaymentReceipt r left join fetch r.booking where r.provider=:provider"
                + " and r.accountNumber=:account and r.providerTransactionId=:id")
    Optional<PaymentReceipt> findReceived(String provider, String account, String id);

    @Query(
            "select r from PaymentReceipt r join fetch r.booking b join fetch b.user u join fetch"
                    + " u.account where r.receiptId=:id")
    Optional<PaymentReceipt> findWithBooking(long id);

    /** Only bookings wholly belonging to the cancelled event can receive a full booking refund. */
    @Query(
            "select r from PaymentReceipt r join fetch r.booking b where r.status='CONFIRMED'"
                    + " and b.status=nhom03.natfuticket.enums.BookingStatusEnum.CONFIRMED"
                    + " and exists (select d from BookingDetail d where d.booking=b"
                    + " and d.ticketType.show.event.eventId=:eventId)"
                    + " and not exists (select d from BookingDetail d where d.booking=b"
                    + " and d.ticketType.show.event.eventId<>:eventId)")
    List<PaymentReceipt> findRefundableForCancelledEvent(long eventId);
}
