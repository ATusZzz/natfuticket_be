package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record OrganizerPaymentInfoResponse(
        Long eventId,
        String eventStatus,
        Instant endedAt,
        Instant eligiblePayoutAt,
        PaymentInfoData paymentInfo,
        PayoutData payout,
        boolean editable
) {
    public record PaymentInfoData(
            String bankName,
            String accountHolderName,
            String accountNumber,
            Instant updatedAt
    ) {
        @Override
        public String toString() {
            return "PaymentInfoData[bankName=" + bankName + ", accountHolderName=***, accountNumber=***, updatedAt=" + updatedAt + "]";
        }
    }

    public record PayoutData(
            String payoutCode,
            String status,
            BigDecimal netAmount,
            Instant transferredAt
    ) {}
}
