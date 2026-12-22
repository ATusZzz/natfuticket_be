package nhom03.natfuticket.service.impl;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.repository.EventPaymentInfoRepository;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.service.EventCompletionService;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@Slf4j
public class EventCompletionServiceImpl implements EventCompletionService {

    private static final int MAX_BATCHES_PER_RUN = 20;

    private final EventRepository eventRepository;
    private final ShowRepository showRepository;
    private final EventPaymentInfoRepository paymentInfoRepository;
    private final PaymentInfoReminderEmailService reminderEmailService;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate requiresNewTx;
    private final int batchSize;
    private final Instant reminderActivatedAt;

    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;

    public EventCompletionServiceImpl(
            EventRepository eventRepository,
            ShowRepository showRepository,
            EventPaymentInfoRepository paymentInfoRepository,
            PaymentInfoReminderEmailService reminderEmailService,
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            @Value("${app.events.completion-job.batch-size:50}") int batchSize,
            @Value("${app.events.payment-reminder.activated-at:}") String reminderActivatedAtRaw) {
        this.eventRepository = eventRepository;
        this.showRepository = showRepository;
        this.paymentInfoRepository = paymentInfoRepository;
        this.reminderEmailService = reminderEmailService;
        this.jdbc = jdbc;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.batchSize = Math.max(1, batchSize);
        this.reminderActivatedAt =
                reminderActivatedAtRaw == null || reminderActivatedAtRaw.isBlank()
                        ? null
                        : Instant.parse(reminderActivatedAtRaw.trim());
    }

    @Override
    public int completeEligibleEvents() {
        return completeEligibleEvents(Instant.now());
    }

    @Override
    public int completeEligibleEvents(Instant now) {
        int totalCompleted = 0;
        List<Long> reminderQueue = new ArrayList<>();

        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<Long> candidateIds =
                    eventRepository.findEventIdsEligibleForCompletion(now, batchSize);
            if (candidateIds.isEmpty()) {
                break;
            }

            int completedInBatch = 0;
            for (Long eventId : candidateIds) {
                try {
                    CompletionOutcome outcome = completeSingleEvent(eventId, now);
                    if (outcome.completed()) {
                        completedInBatch++;
                        totalCompleted++;
                        if (outcome.enqueueReminder()) {
                            reminderQueue.add(eventId);
                        }
                    }
                } catch (Exception ex) {
                    log.error(
                            "Không thể tự động kết thúc sự kiện eventId={} errorType={}",
                            eventId,
                            ex.getClass().getSimpleName());
                }
            }

            if (candidateIds.size() < batchSize || completedInBatch == 0) {
                break;
            }
        }

        if (totalCompleted > 0) {
            homepageCache.publicationChanged();
        }

        // Dispatch emails strictly AFTER DB transactions have committed and locks are released.
        if (reminderEmailService.isEnabled()) {
            for (Long eventId : reminderQueue) {
                try {
                    reminderEmailService.dispatchReminder(eventId);
                } catch (Exception ex) {
                    log.warn(
                            "Không thể đưa email nhắc nhận tiền vào hàng đợi cho eventId={} errorType={}",
                            eventId,
                            ex.getClass().getSimpleName());
                }
            }
        }

        return totalCompleted;
    }

    CompletionOutcome completeSingleEvent(Long eventId, Instant now) {
        CompletionOutcome outcome =
                requiresNewTx.execute(
                        status -> {
                            // Acquire row lock without blocking other instances or concurrent cancellations.
                            if (eventRepository.lockPublishedEventSkipLocked(eventId).isEmpty()) {
                                return CompletionOutcome.NONE;
                            }

                            Instant lastActiveShowEnd =
                                    showRepository.findLastActiveShowEndTime(eventId);
                            if (lastActiveShowEnd == null || now.isBefore(lastActiveShowEnd)) {
                                return CompletionOutcome.NONE;
                            }

                            String existingReminderStatus =
                                    jdbc.queryForObject(
                                            "SELECT payment_info_reminder_status FROM events WHERE event_id = ?",
                                            String.class,
                                            eventId);

                            boolean hasValidBank = paymentInfoRepository.hasValidPaymentInfo(eventId);
                            boolean beforeActivation =
                                    reminderActivatedAt != null
                                            && lastActiveShowEnd.isBefore(reminderActivatedAt);
                            boolean shouldSkipReminder =
                                    existingReminderStatus != null
                                            || hasValidBank
                                            || beforeActivation;

                            String nextReminderStatus =
                                    existingReminderStatus != null
                                            ? existingReminderStatus
                                            : (shouldSkipReminder ? "SKIPPED" : "PENDING");
                            Timestamp nextRetryAt =
                                    existingReminderStatus == null && !shouldSkipReminder
                                            ? Timestamp.from(now)
                                            : null;

                            int updated =
                                    jdbc.update(
                                            """
                                            UPDATE events
                                            SET status = 'COMPLETED',
                                                updated_at = ?,
                                                payment_info_reminder_status = ?,
                                                payment_info_reminder_next_retry_at = COALESCE(payment_info_reminder_next_retry_at, ?)
                                            WHERE event_id = ?
                                              AND status = 'PUBLISHED'
                                            """,
                                            Timestamp.from(now),
                                            nextReminderStatus,
                                            nextRetryAt,
                                            eventId);

                            if (updated != 1) {
                                return CompletionOutcome.NONE;
                            }

                            boolean shouldDispatch =
                                    existingReminderStatus == null && !shouldSkipReminder;
                            log.info(
                                    "Tự động chuyển sự kiện sang COMPLETED eventId={} reminderStatus={}",
                                    eventId,
                                    nextReminderStatus);
                            return new CompletionOutcome(true, shouldDispatch);
                        });
        return outcome == null ? CompletionOutcome.NONE : outcome;
    }

    record CompletionOutcome(boolean completed, boolean enqueueReminder) {
        static final CompletionOutcome NONE = new CompletionOutcome(false, false);
    }
}
