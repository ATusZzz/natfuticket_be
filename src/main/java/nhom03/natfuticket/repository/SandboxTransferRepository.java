package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.SandboxTransfer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

public interface SandboxTransferRepository extends JpaRepository<SandboxTransfer, Long> {
    @Transactional
    @Query(
            value =
                    """
INSERT INTO sandbox_transfers(booking_id,refund_id,operation_key,source_bank_account_id,destination_bank_account_id,amount,debit_status,credit_status,created_at,updated_at)
VALUES (:bookingId,:refundId,:key,:source,:destination,:amount,'WAITING','WAITING',clock_timestamp(),clock_timestamp())
ON CONFLICT(operation_key) DO UPDATE SET operation_key=excluded.operation_key RETURNING transfer_id
""",
            nativeQuery = true)
    long prepareTransfer(
            long bookingId,
            Long refundId,
            String key,
            String source,
            String destination,
            BigDecimal amount);

    @Query("select s from SandboxTransfer s join fetch s.booking where s.transferId=:id")
    SandboxTransfer findTransfer(long id);

    @Transactional
    @Modifying
    @Query(
            value =
                    """
UPDATE sandbox_transfers SET debit_status=CASE WHEN :debit THEN 'PROCESSING' ELSE debit_status END,
credit_status=CASE WHEN :debit THEN credit_status ELSE 'PROCESSING' END,updated_at=clock_timestamp()
WHERE transfer_id=:id AND CASE WHEN :debit THEN debit_status ELSE credit_status END='WAITING'
""",
            nativeQuery = true)
    int claimStep(long id, boolean debit);

    @Transactional
    @Modifying
    @Query(
            value =
                    """
UPDATE sandbox_transfers SET
debit_status=CASE WHEN :debit THEN :status ELSE debit_status END,
credit_status=CASE WHEN :debit THEN credit_status ELSE :status END,
debit_transaction_id=CASE WHEN :debit THEN COALESCE(:transactionId,debit_transaction_id) ELSE debit_transaction_id END,
credit_transaction_id=CASE WHEN :debit THEN credit_transaction_id ELSE COALESCE(:transactionId,credit_transaction_id) END,
last_error=:error,updated_at=clock_timestamp() WHERE transfer_id=:id
""",
            nativeQuery = true)
    int saveStepResult(long id, boolean debit, String status, String transactionId, String error);
}
