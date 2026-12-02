package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.RefundRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class CancellationEmailService {
    private final JdbcTemplate jdbc;
    private final RefundRepository refunds;
    private final BookingRepository bookings;
    private final JavaMailSender sender;

    @Value("${spring.mail.username}")
    private String from;

    // Participates in the event cancellation transaction.
    public void enqueue(long refundId) {
        jdbc.update("INSERT INTO cancellation_emails(refund_id) VALUES (?) ON CONFLICT DO NOTHING", refundId);
    }

    @Async("mailExecutor")
    public void dispatch(long refundId) {
        send(refundId);
    }

    @Scheduled(fixedDelayString = "${mail.cancellation-retry-delay-ms:300000}")
    public void retryWaiting() {
        jdbc.queryForList("SELECT refund_id FROM cancellation_emails WHERE status='WAITING' AND "
                + "(attempted_at IS NULL OR attempted_at < clock_timestamp() - interval '5 minutes') ORDER BY refund_id LIMIT 100", Long.class)
                .forEach(this::send);
    }

    void send(long refundId) {
        if (jdbc.update("UPDATE cancellation_emails SET status='SENDING', attempted_at=clock_timestamp() "
                + "WHERE refund_id=? AND status='WAITING'", refundId) != 1) return;
        try {
            var refund = refunds.findWithReceipt(refundId).orElseThrow();
            var booking = bookings.findForReceipt(refund.getPaymentReceipt().getBooking().getBookingId()).orElseThrow();
            var details = booking.getDetails();
            String html = new ClassPathResource("templates/mail/event-cancellation.html")
                    .getContentAsString(StandardCharsets.UTF_8);
            html = html.replace("{{contactName}}", escape(booking.getContactName()))
                    .replace("{{eventTitle}}", escape(details.getFirst().getTicketType().getShow().getEvent().getTitle()))
                    .replace("{{ticketTypes}}", escape(details.stream().map(d -> d.getTicketType().getName())
                            .distinct().collect(java.util.stream.Collectors.joining(", "))))
                    .replace("{{bookingCode}}", escape(booking.getBookingCode()))
                    .replace("{{refundAmount}}", escape(NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(refund.getAmount()) + " đ"));
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, "UTF-8");
            helper.setFrom(from);
            helper.setTo(booking.getContactEmail());
            helper.setSubject("[NATFU Ticket] Thông báo hủy sự kiện - " + booking.getBookingCode());
            helper.setText(html, true);
            sender.send(message);
            jdbc.update("UPDATE cancellation_emails SET status='SENT', sent_at=clock_timestamp(), last_error=NULL WHERE refund_id=?", refundId);
        } catch (Exception ex) {
            jdbc.update("UPDATE cancellation_emails SET status='WAITING', last_error=? WHERE refund_id=?", "Không thể gửi email thông báo hủy sự kiện.", refundId);
            log.error("Không thể gửi email hủy sự kiện cho refund {}", refundId, ex);
        }
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
