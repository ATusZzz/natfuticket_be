package nhom03.natfuticket.service.impl;

import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.request.EventPaymentInfoRequest;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse.PaymentInfoData;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse.PayoutData;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.EventPaymentInfo;
import nhom03.natfuticket.entity.Payout;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.repository.EventPaymentInfoRepository;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.PayoutRepository;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.service.EventCompletionRules;
import nhom03.natfuticket.service.OrganizerPaymentInfoService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
@Slf4j
public class OrganizerPaymentInfoServiceImpl implements OrganizerPaymentInfoService {

    private final EventRepository eventRepository;
    private final ShowRepository showRepository;
    private final EventPaymentInfoRepository paymentInfoRepository;
    private final PayoutRepository payoutRepository;
    private final Duration payoutWaitDuration;

    public OrganizerPaymentInfoServiceImpl(
            EventRepository eventRepository,
            ShowRepository showRepository,
            EventPaymentInfoRepository paymentInfoRepository,
            PayoutRepository payoutRepository,
            @Value("${app.payout.wait-hours:48}") long payoutWaitHours) {
        this.eventRepository = eventRepository;
        this.showRepository = showRepository;
        this.paymentInfoRepository = paymentInfoRepository;
        this.payoutRepository = payoutRepository;
        this.payoutWaitDuration = Duration.ofHours(Math.max(0, payoutWaitHours));
    }

    @Override
    @Transactional(readOnly = true)
    public OrganizerPaymentInfoResponse getPaymentInfo(Long eventId, Long organizerUserId) {
        Event event =
                eventRepository
                        .findById(eventId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));

        requireOwner(event, organizerUserId);

        Instant now = Instant.now();
        Instant endedAt = showRepository.findLastActiveShowEndTime(eventId);
        if (!EventCompletionRules.hasEffectivelyEnded(event.getStatus(), endedAt, now)) {
            if (event.getStatus() == EventStatusEnum.CANCELLED) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Sự kiện đã bị hủy nên không có thông tin nhận tiền.");
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Sự kiện chưa kết thúc. Bạn có thể bổ sung thông tin nhận tiền sau khi sự kiện kết thúc.");
        }

        Optional<Payout> payoutOpt = payoutRepository.findByEvent_EventId(eventId);
        PayoutStatusEnum payoutStatus = payoutOpt.map(Payout::getStatus).orElse(null);
        Optional<EventPaymentInfo> paymentInfoOpt =
                paymentInfoRepository.findByEvent_EventId(eventId);
        boolean editable =
                EventCompletionRules.canEditPaymentInfo(
                        event.getStatus(), endedAt, payoutStatus, now);

        return toResponse(event, endedAt, paymentInfoOpt.orElse(null), payoutOpt.orElse(null), editable);
    }

    @Override
    @Transactional
    public OrganizerPaymentInfoResponse upsertPaymentInfo(
            Long eventId, EventPaymentInfoRequest request, Long organizerUserId) {
        String bankName = request.bankName() == null ? "" : request.bankName().trim();
        String accountHolderName =
                request.accountHolderName() == null ? "" : request.accountHolderName().trim();
        String accountNumber = request.accountNumber() == null ? "" : request.accountNumber();

        if (!EventCompletionRules.isValidBankFields(bankName, accountHolderName, accountNumber)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Thông tin nhận tiền không hợp lệ. Vui lòng kiểm tra tên ngân hàng, tên chủ tài khoản và số tài khoản.");
        }

        // Lock order MUST match AdminPayoutServiceImpl: events -> event_payment_infos -> payouts
        Long lockedEventId = eventRepository.lockEventForUpdate(eventId);
        if (lockedEventId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện.");
        }

        Event event =
                eventRepository
                        .findById(eventId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));

        requireOwner(event, organizerUserId);

        Instant now = Instant.now();
        Instant endedAt = showRepository.findLastActiveShowEndTime(eventId);
        if (!EventCompletionRules.hasEffectivelyEnded(event.getStatus(), endedAt, now)) {
            if (event.getStatus() == EventStatusEnum.CANCELLED) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Sự kiện đã bị hủy nên không thể bổ sung thông tin nhận tiền.");
            }
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Sự kiện chưa kết thúc. Bạn có thể bổ sung thông tin nhận tiền sau khi sự kiện kết thúc.");
        }

        // Step 2 in lock order: lock existing event_payment_infos row if present.
        paymentInfoRepository.lockByEventId(eventId);

        // Step 3 in lock order: lock & read freshest payouts row directly from database.
        Optional<Payout> payoutOpt = payoutRepository.lockByEventId(eventId);
        Payout payout = payoutOpt.orElse(null);
        PayoutStatusEnum payoutStatus = payout == null ? null : payout.getStatus();

        if (EventCompletionRules.payoutLocked(payoutStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Thông tin nhận tiền đã được khóa do phiếu thanh toán đã được lập.");
        }

        Optional<EventPaymentInfo> existingOpt = paymentInfoRepository.findByEvent_EventId(eventId);
        EventPaymentInfo entity;
        boolean created;
        if (existingOpt.isPresent()) {
            entity = existingOpt.get();
            entity.setBankName(bankName);
            entity.setAccountHolderName(accountHolderName);
            entity.setAccountNumber(accountNumber);
            // Force updated_at refresh so Admin fingerprint always detects every save.
            entity.setUpdatedAt(now);
            created = false;
        } else {
            entity = new EventPaymentInfo();
            entity.setEvent(event);
            entity.setBankName(bankName);
            entity.setAccountHolderName(accountHolderName);
            entity.setAccountNumber(accountNumber);
            created = true;
        }

        entity = paymentInfoRepository.saveAndFlush(entity);
        if (!created && entity.getPaymentInfoId() != null) {
            // Ensure updated_at is explicitly persisted even if values were unchanged.
            paymentInfoRepository.touchUpdatedAt(entity.getPaymentInfoId(), now);
            entity.setUpdatedAt(now);
        }

        // Stop any pending payment-info reminder once valid bank details have been saved.
        if ("PENDING".equals(event.getPaymentInfoReminderStatus())
                || "PROCESSING".equals(event.getPaymentInfoReminderStatus())
                || event.getPaymentInfoReminderStatus() == null) {
            event.setPaymentInfoReminderStatus("SKIPPED");
            event.setPaymentInfoReminderNextRetryAt(null);
            event.setPaymentInfoReminderClaimedAt(null);
            eventRepository.saveAndFlush(event);
        }

        log.info(
                "Cập nhật thông tin nhận tiền sự kiện eventId={} organizerUserId={} created={}",
                eventId,
                organizerUserId,
                created);

        boolean editable =
                EventCompletionRules.canEditPaymentInfo(
                        event.getStatus(), endedAt, payoutStatus, now);

        return toResponse(event, endedAt, entity, payout, editable);
    }

    private static void requireOwner(Event event, Long organizerUserId) {
        if (event.getOrganizer() == null
                || !event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Bạn không có quyền truy cập thông tin nhận tiền của sự kiện này.");
        }
    }

    private OrganizerPaymentInfoResponse toResponse(
            Event event,
            Instant endedAt,
            EventPaymentInfo paymentInfo,
            Payout payout,
            boolean editable) {
        PaymentInfoData paymentData =
                paymentInfo == null
                        ? null
                        : new PaymentInfoData(
                                paymentInfo.getBankName(),
                                paymentInfo.getAccountHolderName(),
                                paymentInfo.getAccountNumber(),
                                paymentInfo.getUpdatedAt());

        PayoutData payoutData =
                payout == null
                        ? null
                        : new PayoutData(
                                payout.getPayoutCode(),
                                payout.getStatus().name(),
                                payout.getNetAmount(),
                                payout.getTransferredAt());

        Instant eligiblePayoutAt =
                EventCompletionRules.eligiblePayoutAt(endedAt, payoutWaitDuration);

        return new OrganizerPaymentInfoResponse(
                event.getEventId(),
                event.getStatus().name(),
                endedAt,
                eligiblePayoutAt,
                paymentData,
                payoutData,
                editable);
    }
}
