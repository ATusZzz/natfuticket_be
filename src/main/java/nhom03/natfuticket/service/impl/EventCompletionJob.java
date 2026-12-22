package nhom03.natfuticket.service.impl;

import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.service.EventCompletionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class EventCompletionJob {

    private final EventCompletionService eventCompletionService;
    private final PaymentInfoReminderEmailService reminderEmailService;
    private final boolean completionEnabled;
    private final boolean reminderEnabled;

    public EventCompletionJob(
            EventCompletionService eventCompletionService,
            PaymentInfoReminderEmailService reminderEmailService,
            @Value("${app.events.completion-job.enabled:true}") boolean completionEnabled,
            @Value("${app.events.payment-reminder.job-enabled:true}") boolean reminderEnabled) {
        this.eventCompletionService = eventCompletionService;
        this.reminderEmailService = reminderEmailService;
        this.completionEnabled = completionEnabled;
        this.reminderEnabled = reminderEnabled;
    }

    @Scheduled(fixedDelayString = "${app.events.completion-job.delay-ms:60000}")
    public void runEventCompletion() {
        if (!completionEnabled) {
            return;
        }
        try {
            eventCompletionService.completeEligibleEvents();
        } catch (Exception ex) {
            log.error(
                    "Lỗi khi chạy tác vụ tự động kết thúc sự kiện errorType={}",
                    ex.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${app.events.payment-reminder.delay-ms:60000}")
    public void runPaymentInfoReminderRetry() {
        if (!reminderEnabled || !reminderEmailService.isEnabled()) {
            return;
        }
        try {
            for (Long eventId : reminderEmailService.dueReminderIds()) {
                // Claim on the mail executor when the worker starts.
                reminderEmailService.dispatchReminder(eventId);
            }
        } catch (Exception ex) {
            log.error(
                    "Lỗi khi chạy tác vụ thử lại email nhắc thông tin nhận tiền errorType={}",
                    ex.getClass().getSimpleName());
        }
    }
}
