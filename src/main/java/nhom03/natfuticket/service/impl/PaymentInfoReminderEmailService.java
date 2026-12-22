package nhom03.natfuticket.service.impl;

import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.repository.EventPaymentInfoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
@Slf4j
public class PaymentInfoReminderEmailService {

    private static final DateTimeFormatter VN_DATE_TIME =
            DateTimeFormatter.ofPattern("HH:mm - dd/MM/yyyy");
    private static final Pattern BASIC_EMAIL =
            Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]+$");
    private static final String TEMPLATE_PATH = "templates/mail/payment-info-reminder.html";
    private static final int RETRY_BATCH_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final EventPaymentInfoRepository paymentInfos;
    private final JavaMailSender mailSender;
    private final String from;
    private final String frontendUrl;
    private final ZoneId zone;
    private final long payoutWaitHours;
    private final boolean enabled;
    private final int maxAttempts;
    private final Duration retryDelay;
    private final Duration staleClaimDuration;
    private final ConcurrentHashMap<Long, Integer> inFlight = new ConcurrentHashMap<>();

    public PaymentInfoReminderEmailService(
            JdbcTemplate jdbc,
            EventPaymentInfoRepository paymentInfos,
            JavaMailSender mailSender,
            @Value("${spring.mail.username}") String from,
            @Value("${FRONTEND_URL}") String frontendUrl,
            @Value("${app.events.time-zone:Asia/Ho_Chi_Minh}") String timeZone,
            @Value("${app.payout.wait-hours:48}") long payoutWaitHours,
            @Value("${app.events.payment-reminder.enabled:true}") boolean enabled,
            @Value("${app.events.payment-reminder.max-attempts:5}") int maxAttempts,
            @Value("${app.events.payment-reminder.retry-delay-seconds:300}") long retryDelaySeconds,
            @Value("${app.events.payment-reminder.stale-claim-seconds:300}") long staleClaimSeconds) {
        this.jdbc = jdbc;
        this.paymentInfos = paymentInfos;
        this.mailSender = mailSender;
        this.from = from;
        this.frontendUrl = frontendUrl;
        this.zone = ZoneId.of(timeZone);
        this.payoutWaitHours = Math.max(0, payoutWaitHours);
        this.enabled = enabled;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryDelay = Duration.ofSeconds(Math.max(1, retryDelaySeconds));
        this.staleClaimDuration = Duration.ofSeconds(Math.max(1, staleClaimSeconds));
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Async("mailExecutor")
    public void dispatchReminder(Long eventId) {
        if (!enabled || eventId == null) {
            return;
        }
        sendReminderIfEligible(eventId, Instant.now());
    }

    List<Long> dueReminderIds() {
        Instant now = Instant.now();
        Instant staleBefore = now.minus(staleClaimDuration);
        // A process may have stopped during its last permitted attempt.
        jdbc.update("""
                UPDATE events SET payment_info_reminder_status = 'FAILED',
                    payment_info_reminder_claimed_at = NULL, payment_info_reminder_next_retry_at = NULL
                WHERE payment_info_reminder_status = 'PROCESSING'
                  AND payment_info_reminder_attempts >= ? AND payment_info_reminder_claimed_at < ?
                """, maxAttempts, Timestamp.from(staleBefore));
        return jdbc.queryForList(
                """
                SELECT event_id
                FROM events
                WHERE status = 'COMPLETED'
                  AND payment_info_reminder_attempts < ?
                  AND (
                      (payment_info_reminder_status = 'PENDING'
                       AND (payment_info_reminder_next_retry_at IS NULL
                            OR payment_info_reminder_next_retry_at <= ?))
                      OR (payment_info_reminder_status = 'PROCESSING'
                          AND payment_info_reminder_claimed_at < ?)
                  )
                ORDER BY event_id ASC
                LIMIT ?
                """,
                Long.class,
                maxAttempts,
                Timestamp.from(now),
                Timestamp.from(staleBefore),
                RETRY_BATCH_SIZE);
    }

    // A slow SMTP connection must not be mistaken for a dead worker on another server.
    @Scheduled(fixedDelayString = "#{T(java.lang.Math).max(1L, ${app.events.payment-reminder.stale-claim-seconds:300}L) * 1000 / 3}")
    public void renewActiveClaims() {
        inFlight.forEach((eventId, attempt) -> {
            if (attempt > 0) {
                jdbc.update("""
                        UPDATE events SET payment_info_reminder_claimed_at = clock_timestamp()
                        WHERE event_id = ? AND payment_info_reminder_status = 'PROCESSING'
                          AND payment_info_reminder_attempts = ?
                        """, eventId, attempt);
            }
        });
    }

    public boolean sendReminderIfEligible(Long eventId, Instant now) {
        if (!enabled || eventId == null || inFlight.putIfAbsent(eventId, 0) != null) {
            return false;
        }
        try {
            return claimAndSend(eventId, now);
        } finally {
            inFlight.remove(eventId);
        }
    }

    private boolean claimAndSend(Long eventId, Instant now) {
        Instant staleBefore = now.minus(staleClaimDuration);
        // The increasing attempt number prevents stale workers from overwriting results.
        List<Integer> claims = jdbc.queryForList(
                """
                UPDATE events
                SET payment_info_reminder_status = 'PROCESSING',
                    payment_info_reminder_claimed_at = ?,
                    payment_info_reminder_attempts = payment_info_reminder_attempts + 1
                WHERE event_id = ?
                  AND status = 'COMPLETED'
                  AND payment_info_reminder_attempts < ?
                  AND (
                      (payment_info_reminder_status = 'PENDING'
                       AND (payment_info_reminder_next_retry_at IS NULL
                            OR payment_info_reminder_next_retry_at <= ?))
                      OR (payment_info_reminder_status = 'PROCESSING'
                          AND payment_info_reminder_claimed_at < ?)
                  )
                RETURNING payment_info_reminder_attempts
                """,
                Integer.class,
                Timestamp.from(now),
                eventId,
                maxAttempts,
                Timestamp.from(now),
                Timestamp.from(staleBefore));

        if (claims.isEmpty()) {
            return false;
        }
        int attempt = claims.getFirst();
        inFlight.put(eventId, attempt);

        try {
            // Re-check bank info before sending or retrying so reminders stop as soon as organizer submits valid info.
            if (paymentInfos.hasValidPaymentInfo(eventId)) {
                markSkipped(eventId, attempt);
                return false;
            }

            List<ReminderTarget> targets = jdbc.query(
                    """
                    SELECT e.event_id,
                           e.title,
                           e.status,
                           e.payment_info_reminder_attempts,
                           u.full_name,
                           a.email,
                           a.role,
                           (
                               SELECT MAX(s.end_time)
                               FROM shows s
                               WHERE s.event_id = e.event_id AND s.status <> 'CANCELLED'
                           ) AS ended_at
                    FROM events e
                    JOIN users u ON u.user_id = e.organizer_id
                    JOIN accounts a ON a.account_id = u.account_id
                    WHERE e.event_id = ?
                      AND NOT EXISTS (
                          SELECT 1 FROM payouts p WHERE p.event_id = e.event_id AND p.status <> 'REJECTED'
                      )
                    """,
                    (rs, rowNum) -> {
                        Timestamp endedTs = rs.getTimestamp("ended_at");
                        return new ReminderTarget(
                                rs.getLong("event_id"),
                                rs.getString("title"),
                                rs.getString("status"),
                                rs.getInt("payment_info_reminder_attempts"),
                                rs.getString("full_name"),
                                rs.getString("email"),
                                rs.getString("role"),
                                endedTs == null ? null : endedTs.toInstant());
                    },
                    eventId);

            if (targets.isEmpty()) {
                markSkipped(eventId, attempt);
                return false;
            }

            ReminderTarget target = targets.getFirst();
            if (!"COMPLETED".equals(target.status())
                    || !"ORGANIZER".equals(target.role())
                    || target.endedAt() == null
                    || now.isBefore(target.endedAt())
                    || target.attempts() != attempt
                    || !isValidEmail(target.organizerEmail())) {
                markSkipped(eventId, attempt);
                return false;
            }

            RenderedEmail rendered = renderEmail(target, now);
            var mimeMessage = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(target.organizerEmail().trim());
            helper.setSubject(rendered.subject());
            helper.setText(rendered.plainText(), rendered.html());
            if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM events
                      WHERE event_id = ? AND status = 'COMPLETED'
                        AND payment_info_reminder_status = 'PROCESSING'
                        AND payment_info_reminder_attempts = ?)
                    """, Boolean.class, eventId, attempt))) {
                return false;
            }
            mailSender.send(mimeMessage);
        } catch (Exception ex) {
            boolean exhausted = attempt >= maxAttempts;
            if (finishAttempt(eventId, attempt, exhausted ? "FAILED" : "PENDING",
                    exhausted ? null : Timestamp.from(now.plus(retryDelay)), null)) {
                log.warn("Gửi email nhắc nhận tiền thất bại eventId={} attempt={}/{} errorType={}",
                        eventId, attempt, maxAttempts, ex.getClass().getSimpleName());
            }
            return false;
        }
        // A DB error after SMTP acceptance is not an SMTP failure.
        return finishAttempt(eventId, attempt, "SENT", null, Timestamp.from(now));
    }

    public RenderedEmail renderEmail(ReminderTarget target, Instant referenceNow) throws IOException {
        String organizerName =
                target.organizerName() == null || target.organizerName().isBlank()
                        ? "Nhà tổ chức"
                        : target.organizerName().trim();
        String eventName =
                target.eventTitle() == null || target.eventTitle().isBlank()
                        ? "Sự kiện #" + target.eventId()
                        : target.eventTitle().trim();

        String safeSubjectEventName = eventName.replace("\r", " ").replace("\n", " ");
        String subject = "[NATFU Ticket] Bổ sung thông tin nhận tiền cho sự kiện \"" + safeSubjectEventName + "\"";

        Instant eligiblePayoutAt = target.endedAt().plus(Duration.ofHours(payoutWaitHours));
        String eventEndFormatted = formatVietnamTime(target.endedAt());
        String eligiblePayoutFormatted = formatVietnamTime(eligiblePayoutAt);
        String paymentInfoUrl = buildPaymentInfoUrl(target.eventId());
        String currentYear = String.valueOf(ZonedDateTime.ofInstant(referenceNow, zone).getYear());

        String template = new ClassPathResource(TEMPLATE_PATH)
                .getContentAsString(StandardCharsets.UTF_8);

        String html = template
                .replace("{{organizerName}}", escape(organizerName))
                .replace("{{eventName}}", escape(eventName))
                .replace("{{eventEndTime}}", escape(eventEndFormatted))
                .replace("{{eligiblePayoutTime}}", escape(eligiblePayoutFormatted))
                .replace("{{waitHours}}", String.valueOf(payoutWaitHours))
                .replace("{{paymentInfoUrl}}", escape(paymentInfoUrl))
                .replace("{{currentYear}}", escape(currentYear));

        String plainText = buildPlainText(
                organizerName,
                eventName,
                eventEndFormatted,
                eligiblePayoutFormatted,
                paymentInfoUrl,
                currentYear);

        return new RenderedEmail(subject, html, plainText, paymentInfoUrl);
    }

    public String buildPaymentInfoUrl(Long eventId) {
        String base = frontendUrl == null ? "" : frontendUrl.trim().replaceAll("/+$", "");
        if (base.isEmpty()) {
            throw new IllegalStateException("Chưa cấu hình FRONTEND_URL cho đường dẫn email.");
        }
        return base + "/tong-quan-btc?eventId=" + eventId + "&action=payment-info";
    }

    private String formatVietnamTime(Instant instant) {
        return VN_DATE_TIME.format(ZonedDateTime.ofInstant(instant, zone));
    }

    private String buildPlainText(
            String organizerName,
            String eventName,
            String eventEndTime,
            String eligiblePayoutTime,
            String paymentInfoUrl,
            String currentYear) {
        return """
                NATFU Ticket
                SỰ KIỆN CỦA BẠN ĐÃ KẾT THÚC

                Xin chào %s,

                Cảm ơn bạn đã đồng hành cùng NATFU Ticket trong quá trình tổ chức sự kiện.

                Sự kiện "%s" của bạn đã kết thúc. Để chúng tôi có thể thực hiện đối soát và thanh toán doanh thu sự kiện, vui lòng bổ sung thông tin tài khoản ngân hàng của bạn.

                --------------------------------------------------
                THÔNG TIN SỰ KIỆN
                Tên sự kiện: %s
                Thời gian kết thúc: %s
                Trạng thái nhận tiền: Chưa bổ sung thông tin tài khoản
                Thời điểm sớm nhất có thể lập phiếu đối soát: %s
                --------------------------------------------------

                Bổ sung thông tin nhận tiền tại:
                %s

                LƯU Ý:
                - Quá trình đối soát được thực hiện sau tối thiểu %d giờ kể từ thời điểm kết thúc suất diễn cuối cùng, khi sự kiện đáp ứng đầy đủ các điều kiện thanh toán.
                - Vui lòng kiểm tra kỹ tên ngân hàng, tên chủ tài khoản và số tài khoản trước khi lưu.
                - Thông tin nhận tiền sẽ được khóa chỉnh sửa khi phiếu thanh toán được lập. Nếu phiếu bị từ chối, bạn có thể cập nhật lại thông tin theo yêu cầu.
                - Vì lý do bảo mật, NATFU Ticket không yêu cầu bạn cung cấp mật khẩu, mã OTP hoặc thông tin đăng nhập ngân hàng qua email.
                - Nếu đường dẫn không hoạt động, vui lòng đăng nhập NATFU Ticket và chọn: Quản lý sự kiện -> Bảng điều khiển sự kiện -> Thông tin nhận tiền.

                Trân trọng,
                Đội ngũ NATFU Ticket

                © %s NATFU Ticket. Tất cả quyền được bảo lưu.
                Đây là email được gửi tự động từ hệ thống NATFU Ticket.
                """.formatted(
                organizerName,
                eventName,
                eventName,
                eventEndTime,
                eligiblePayoutTime,
                paymentInfoUrl,
                payoutWaitHours,
                currentYear);
    }

    private void markSkipped(Long eventId, int attempt) {
        finishAttempt(eventId, attempt, "SKIPPED", null, null);
    }

    private boolean finishAttempt(Long eventId, int attempt, String status, Timestamp retryAt, Timestamp sentAt) {
        return jdbc.update("""
                UPDATE events SET payment_info_reminder_status = ?,
                    payment_info_reminder_next_retry_at = ?, payment_info_reminder_sent_at = ?,
                    payment_info_reminder_claimed_at = NULL
                WHERE event_id = ? AND payment_info_reminder_status = 'PROCESSING'
                  AND payment_info_reminder_attempts = ?
                """, status, retryAt, sentAt, eventId, attempt) == 1;
    }

    private static boolean isValidEmail(String email) {
        return email != null && BASIC_EMAIL.matcher(email.trim()).matches();
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    public record ReminderTarget(
            Long eventId,
            String eventTitle,
            String status,
            int attempts,
            String organizerName,
            String organizerEmail,
            String role,
            Instant endedAt) {}

    public record RenderedEmail(
            String subject, String html, String plainText, String paymentInfoUrl) {}
}
