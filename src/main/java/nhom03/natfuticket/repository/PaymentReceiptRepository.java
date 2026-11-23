package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.PaymentReceipt;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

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
}
