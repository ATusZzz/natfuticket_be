package nhom03.natfuticket.service;

import nhom03.natfuticket.entity.EventPaymentInfo;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;

import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Shared business rules for determining event completion, cancellation eligibility,
 * and organizer payment-info access/editability.
 */
public final class EventCompletionRules {

    public static final Pattern ACCOUNT_NUMBER_PATTERN = Pattern.compile("^[0-9]{1,50}$");

    private EventCompletionRules() {}

    // A status flag alone cannot authorize access to bank details.
    public static boolean hasEffectivelyEnded(
            EventStatusEnum status, Instant lastActiveShowEnd, Instant now) {
        return (status == EventStatusEnum.PUBLISHED || status == EventStatusEnum.COMPLETED)
                && lastActiveShowEnd != null
                && !now.isBefore(lastActiveShowEnd);
    }

    private static final Duration CHECK_IN_LEAD = Duration.ofHours(12);

    public static boolean canScanShow(ShowStatusEnum status, Instant startTime, Instant endTime, Instant now) {
        return nextCheckInChange(status, startTime, endTime, now) != null
                && !now.isBefore(startTime.minus(CHECK_IN_LEAD));
    }

    // The dashboard refreshes at the next opening or closing, even between shows.
    public static Instant nextCheckInChange(ShowStatusEnum status, Instant startTime, Instant endTime, Instant now) {
        if ((status != ShowStatusEnum.SCHEDULED && status != ShowStatusEnum.ONGOING)
                || startTime == null || endTime == null || !startTime.isBefore(endTime) || !now.isBefore(endTime)) {
            return null;
        }
        Instant opensAt = startTime.minus(CHECK_IN_LEAD);
        return now.isBefore(opensAt) ? opensAt : endTime;
    }

    public static boolean payoutLocked(PayoutStatusEnum status) {
        return status != null && status != PayoutStatusEnum.REJECTED;
    }

    public static boolean canCancel(
            EventStatusEnum status, Instant lastActiveShowEnd, PayoutStatusEnum payout, Instant now) {
        return status != null && status != EventStatusEnum.CANCELLED && status != EventStatusEnum.COMPLETED
                && !payoutLocked(payout) && !hasEffectivelyEnded(status, lastActiveShowEnd, now);
    }

    public static boolean canEditPaymentInfo(
            EventStatusEnum status,
            Instant lastActiveShowEnd,
            PayoutStatusEnum payoutStatus,
            Instant now) {
        if (!hasEffectivelyEnded(status, lastActiveShowEnd, now)) {
            return false;
        }
        return !payoutLocked(payoutStatus);
    }

    public static boolean isValidPaymentInfo(EventPaymentInfo info) {
        if (info == null) {
            return false;
        }
        return isValidBankFields(
                info.getBankName(), info.getAccountHolderName(), info.getAccountNumber());
    }

    public static boolean isValidBankFields(
            String bankName, String accountHolderName, String accountNumber) {
        return bankName != null
                && !bankName.trim().isEmpty()
                && bankName.trim().length() <= 150
                && accountHolderName != null
                && !accountHolderName.trim().isEmpty()
                && accountHolderName.trim().length() <= 150
                && accountNumber != null
                && ACCOUNT_NUMBER_PATTERN.matcher(accountNumber).matches();
    }

    public static Instant eligiblePayoutAt(Instant endedAt, Duration waitDuration) {
        if (endedAt == null) {
            return null;
        }
        return endedAt.plus(waitDuration);
    }
}
