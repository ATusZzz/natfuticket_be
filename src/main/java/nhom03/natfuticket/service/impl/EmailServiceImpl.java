package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.service.EmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.ReceiptData;
import nhom03.natfuticket.entity.Payment;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.PaymentRepository;
import nhom03.natfuticket.repository.PaymentReceiptRepository;
import nhom03.natfuticket.service.PDFService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.util.HtmlUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final PaymentReceiptRepository paymentReceipts;
    private final PDFService pdfService;
    private final SePayConfig sePayConfig;
    private final ThreadPoolTaskExecutor mailExecutor;

    @Override
    @Async("mailExecutor")
    public void sendPaymentConfirmationAsync(long bookingId) {
        if (bookings.claimEmail(bookingId) == 1) composeAndSend(bookingId);
    }

    @Override
    public void resendConfirmationEmail(long accountId, String code) {
        var b =
                bookings.findOwnedBooking(accountId, code)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy đơn."));
        if (b.getStatus() != BookingStatusEnum.CONFIRMED)
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Chỉ gửi xác nhận cho đơn đã được cấp vé.");
        if (bookings.claimEmail(b.getBookingId()) != 1)
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Vui lòng chờ ít nhất 60 giây giữa các lần gửi email.");
        try {
            mailExecutor.execute(() -> composeAndSend(b.getBookingId()));
        } catch (Exception ex) {
            bookings.saveEmailResult(
                    b.getBookingId(), "FAILED", "EMAIL", "Chưa thể bắt đầu gửi email.");
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Chưa thể gửi email. Vui lòng thử lại sau.");
        }
    }

    private void composeAndSend(long id) {
        String stage = "PDF";
        try {
            var data = createReceiptData(id);
            byte[] pdf = pdfService.createReceipt(data);
            stage = "EMAIL";
            var message = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(data.email());
            helper.setSubject("[NATFU Ticket] Xác nhận đơn " + data.bookingCode());
            helper.setText(renderConfirmationEmail(data), true);
            helper.addAttachment(
                    "Xac-nhan-" + data.bookingCode() + ".pdf",
                    new ByteArrayResource(pdf),
                    "application/pdf");
            mailSender.send(message);
            bookings.saveEmailResult(id, "SENT", null, null);
        } catch (Exception ex) {
            bookings.saveEmailResult(
                    id,
                    "FAILED",
                    stage,
                    "Chưa thể gửi email xác nhận. Bạn vẫn có thể xem vé trong Vé của tôi.");
            log.error("Gửi xác nhận đơn {} lỗi ở bước {}", id, stage, ex);
        }
    }

    private ReceiptData createReceiptData(long id) {
        var b = bookings.findForReceipt(id).orElseThrow();
        var show = b.getDetails().getFirst().getTicketType().getShow();
        var items =
                b.getDetails().stream()
                        .map(
                                d ->
                                        new ReceiptData.Item(
                                                d.getTicketType().getName(),
                                                d.getQuantity(),
                                                d.getUnitPrice(),
                                                d.getSubtotal()))
                        .toList();
        // Lấy mã tham chiếu và thời gian từ cùng giao dịch thanh toán thành công.
        Payment successfulPayment =
                payments.findSuccessful(id).stream()
                        .max(Comparator.comparing(Payment::getPaymentTime,
                                Comparator.nullsFirst(Comparator.naturalOrder())))
                        .orElse(null);
        Instant paidAt = successfulPayment != null && successfulPayment.getPaymentTime() != null
                ? successfulPayment.getPaymentTime() : b.getBookingDate();
        String bankReference = successfulPayment == null ? null
                : paymentReceipts.findBankReferenceByPaymentId(successfulPayment.getPaymentId())
                        .orElse(null);
        return new ReceiptData(
                id,
                b.getBookingCode(),
                bankReference,
                b.getContactEmail(),
                b.getContactName(),
                b.getContactPhone(),
                show.getEvent().getTitle(),
                show.getShowName(),
                show.getStartTime(),
                show.getVenue().getName(),
                paidAt,
                b.getSubtotal(),
                b.getPlatformFeeAmount(),
                b.getTotalAmount(),
                items);
    }

    private String renderConfirmationEmail(ReceiptData r) throws IOException {
        String html =
                new ClassPathResource("templates/mail/payment-confirmation.html")
                        .getContentAsString(StandardCharsets.UTF_8);
        var date =
                DateTimeFormatter.ofPattern("HH:mm, dd/MM/yyyy")
                        .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
        var money = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"));
        var values = new LinkedHashMap<String, String>();
        values.put("contactName", r.contactName());
        values.put("eventTitle", r.eventTitle());
        values.put("showName", r.showName());
        values.put("startsAt", date.format(r.startsAt()));
        values.put("venueName", r.venueName());
        values.put("bookingCode", r.bookingCode());
        values.put("paidAt", date.format(r.paidAt()));
        values.put("subtotal", money.format(r.subtotal()) + " đ");
        values.put("fee", money.format(r.fee()) + " đ");
        values.put("total", money.format(r.total()) + " đ");
        values.put(
                "ticketsUrl",
                sePayConfig.getFrontendUrl().replaceAll("/+$", "") + "/ve-cua-toi?tab=tickets");
        for (var entry : values.entrySet())
            html =
                    html.replace(
                            "{{" + entry.getKey() + "}}", HtmlUtils.htmlEscape(entry.getValue()));
        String referenceRow = "";
        if (r.bankReference() != null && !r.bankReference().isBlank()) {
            referenceRow = "<p style='margin:22px 0 0;font-size:12px;line-height:20px;color:#68727C;'>"
                    + "Mã tham chiếu thanh toán<br><span style='color:#414A52;overflow-wrap:anywhere;word-break:break-all;'>"
                    + HtmlUtils.htmlEscape(r.bankReference()) + "</span></p>";
        }
        html = html.replace("{{paymentReferenceRow}}", referenceRow);
        StringBuilder rows = new StringBuilder();
        for (var item : r.items())
            rows.append("<tr><td style='padding:14px;border-bottom:1px solid #E2DED5'>")
                    .append(HtmlUtils.htmlEscape(item.name()))
                    .append("<br><small>")
                    .append(money.format(item.price()))
                    .append(" đ / vé</small></td><td style='padding:14px;text-align:center'>")
                    .append(item.quantity())
                    .append("</td><td style='padding:14px;text-align:right'>")
                    .append(money.format(item.subtotal()))
                    .append(" đ</td></tr>");
        return html.replace("{{items}}", rows.toString());
    }

    @Value("${spring.mail.username}")
    private String fromEmail;

    @Override
    public void sendPasswordResetOtp(String email, String otp) {
        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(fromEmail);
        message.setTo(email);
        message.setSubject("[NATFU Ticket] Mã OTP đặt lại mật khẩu");
        message.setText("""
                Xin chào,

                Mã OTP đặt lại mật khẩu của bạn là: %s

                Mã có hiệu lực trong 5 phút.
                Vui lòng không chia sẻ mã này cho người khác.

                Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email.
                Mật khẩu hiện tại của bạn chưa bị thay đổi.

                NATFU Ticket
                """.formatted(otp));

        try {
            mailSender.send(message);
        } catch (MailException ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa thể gửi email OTP. Vui lòng thử lại sau.",
                    ex
            );
        }
    }

    @Override
    public void sendVerificationOtp(String email, String otp) {
        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(fromEmail);
        message.setTo(email);
        message.setSubject("[NatfuTicket] Xác thực email");
        message.setText("""
                Xin chào,

                Mã OTP xác thực email của bạn là: %s

                Mã có hiệu lực trong 5 phút.
                Vui lòng không chia sẻ mã này cho người khác.

                Nếu bạn không thực hiện yêu cầu này, hãy bỏ qua email.

                NatfuTicket
                """.formatted(otp));

        try {
            mailSender.send(message);
        } catch (MailException ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa thể gửi email OTP. Vui lòng yêu cầu gửi lại sau 60 giây.",
                    ex
            );
        }
    }
}
