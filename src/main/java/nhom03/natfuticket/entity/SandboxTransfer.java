package nhom03.natfuticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "sandbox_transfers")
public class SandboxTransfer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "transfer_id")
    private Long transferId;

    @Column(name = "operation_key", length = 150)
    private String operationKey;

    @Column(name = "source_bank_account_id", length = 150)
    private String sourceBankAccountId;

    @Column(name = "destination_bank_account_id", length = 150)
    private String destinationBankAccountId;

    @Column(name = "amount", precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "debit_status", length = 150)
    private String debitStatus;

    @Column(name = "credit_status", length = 150)
    private String creditStatus;

    @Column(name = "debit_transaction_id", length = 150)
    private String debitTransactionId;

    @Column(name = "credit_transaction_id", length = 150)
    private String creditTransactionId;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_id")
    private Refund refund;
}
