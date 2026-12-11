package nhom03.natfuticket.service;

import nhom03.natfuticket.service.impl.EmailServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.ReceiptData;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.BookingDetail;
import nhom03.natfuticket.entity.Payment;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.entity.TicketType;
import nhom03.natfuticket.entity.Venue;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.PaymentRepository;
import nhom03.natfuticket.repository.PaymentReceiptRepository;
import nhom03.natfuticket.service.impl.PDFServiceImpl;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

class EmailServiceTests {
    @ParameterizedTest
    @CsvSource({
        "40000, 2000, 42000, 42.000 đ, SB-EMAIL-TEST",
        "200000, 10000, 210000, 210.000 đ, SB-EMAIL-TEST",
        "0, 0, 0, 0 đ, ",
        "1200000, 60000, 1260000, 1.260.000 đ, SB-EMAIL-TEST",
        "40000, 2000, 42000, 42.000 đ, "
    })
    void confirmationUsesHtmlAndReadablePdfWithoutIssuingTicketsAgain(
            String subtotal, String fee, String total, String formattedTotal, String bankReference) throws Exception {
                // Kiểm tra: gửi HTML và PDF đúng thông tin mà không phát hành lại vé.
        BookingRepository bookings = mock(BookingRepository.class);
        PaymentRepository payments = mock(PaymentRepository.class);
        PaymentReceiptRepository receipts = mock(PaymentReceiptRepository.class);
        JavaMailSender sender = mock(JavaMailSender.class);
        SePayConfig config = mock(SePayConfig.class);
        when(config.getFrontendUrl()).thenReturn("http://localhost:5173");
        var service =
                new EmailServiceImpl(
                        sender,
                        bookings,
                        payments,
                        receipts,
                        new PDFServiceImpl(),
                        config,
                        mock(ThreadPoolTaskExecutor.class));
        ReflectionTestUtils.setField(service, "fromEmail", "sender@example.invalid");
        var b = new Booking();
        b.setBookingId(1L);
        b.setBookingCode("NATFU-EMAIL-TEST");
        b.setContactName("Người mua kiểm thử");
        b.setContactEmail("buyer@example.invalid");
        b.setContactPhone("0901234567");
        b.setSubtotal(new BigDecimal(subtotal));
        b.setPlatformFeeAmount(new BigDecimal(fee));
        b.setTotalAmount(new BigDecimal(total));
        b.setBookingDate(Instant.parse("2026-11-19T10:00:00Z"));
        var event = new Event();
        event.setTitle("Sự kiện kiểm thử");
        var venue = new Venue();
        venue.setName("Nhà hát kiểm thử");
        var show = new Show();
        show.setEvent(event);
        show.setVenue(venue);
        show.setShowName("Suất tối");
        show.setStartTime(Instant.parse("2026-12-05T12:00:00Z"));
        var type = new TicketType();
        type.setName("Vé thường");
        type.setShow(show);
        var line = new BookingDetail();
        line.setTicketType(type);
        line.setQuantity(2);
        line.setUnitPrice(b.getSubtotal().divide(BigDecimal.valueOf(2)));
        line.setSubtotal(b.getSubtotal());
        b.getDetails().add(line);
        when(bookings.claimEmail(1L)).thenReturn(1);
        when(bookings.findForReceipt(1L)).thenReturn(Optional.of(b));
        var payment = new Payment();
        payment.setPaymentId(4L);
        payment.setTransactionCode("PAY-EMAIL-TEST");
        payment.setPaymentTime(b.getBookingDate());
        var olderPayment = new Payment();
        olderPayment.setTransactionCode("PAY-OLDER");
        olderPayment.setPaymentTime(b.getBookingDate().minusSeconds(60));
        when(payments.findSuccessful(1L)).thenReturn(List.of(payment, olderPayment));
        when(receipts.findBankReferenceByPaymentId(4L)).thenReturn(Optional.ofNullable(bankReference));
        var message = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(message);
        service.sendPaymentConfirmationAsync(1L);
        verify(sender).send(message);
        verify(bookings).saveEmailResult(1L, "SENT", null, null);
        var body = new ByteArrayOutputStream();
        message.writeTo(body);
        assertTrue(message.getContentType().contains("multipart"));
        Multipart mixed = (Multipart) message.getContent();
        Multipart related = (Multipart) mixed.getBodyPart(0).getContent();
        String html = (String) related.getBodyPart(0).getContent();
        assertTrue(html.contains("Người mua kiểm thử"));
        assertTrue(html.contains("Sự kiện kiểm thử"));
        assertTrue(html.contains("NATFU-EMAIL-TEST"));
        assertTrue(Pattern.compile(
                "(?s)Tổng thanh toán</td>\\s*<td[^>]*>\\s*"
                        + Pattern.quote(formattedTotal) + "\\s*</td>")
                .matcher(html).find(), "Email phải hiển thị tổng tiền đã lưu trên đơn.");
        assertFalse(html.contains("PAY-EMAIL-TEST"));
        assertFalse(html.contains("PAY-OLDER"));
        if (bankReference == null) {
            assertFalse(html.contains("Mã tham chiếu thanh toán"));
        } else {
            assertTrue(html.matches("(?s).*Mã tham chiếu thanh toán<br><span[^>]*>"
                    + Pattern.quote(bankReference) + "</span>.*"));
        }
        assertFalse(html.contains("{{"));
        assertEquals("Xac-nhan-NATFU-EMAIL-TEST.pdf", mixed.getBodyPart(1).getFileName());
        var receipt =
                new ReceiptData(
                        1L,
                        b.getBookingCode(),
                        bankReference,
                        b.getContactEmail(),
                        b.getContactName(),
                        b.getContactPhone(),
                        event.getTitle(),
                        show.getShowName(),
                        show.getStartTime(),
                        venue.getName(),
                        b.getBookingDate(),
                        b.getSubtotal(),
                        b.getPlatformFeeAmount(),
                        b.getTotalAmount(),
                        List.of(
                                new ReceiptData.Item(
                                        type.getName(),
                                        2,
                                        line.getUnitPrice(),
                                        line.getSubtotal())));
        byte[] pdf = new PDFServiceImpl().createReceipt(receipt);
        var reader = new PdfReader(pdf);
        String text = new PdfTextExtractor(reader).getTextFromPage(1);
        assertTrue(text.contains("Người mua kiểm thử"));
        assertTrue(text.contains(formattedTotal));
        reader.close();
        doThrow(new MailSendException("smtp-unavailable")).when(sender).send(message);
        assertDoesNotThrow(() -> service.sendPaymentConfirmationAsync(1L));
        verify(bookings)
                .saveEmailResult(
                        1L,
                        "FAILED",
                        "EMAIL",
                        "Chưa thể gửi email xác nhận. Bạn vẫn có thể xem vé trong Vé của tôi.");
    }

    @Test
    void resendCooldownRejectsRepeatedRequestsBeforeSchedulingEmail() {
        // Kiểm tra: chặn gửi lại email trong thời gian chờ.
        BookingRepository bookings = mock(BookingRepository.class);
        ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
        Booking booking = new Booking();
        booking.setBookingId(12L);
        booking.setStatus(BookingStatusEnum.CONFIRMED);
        when(bookings.findOwnedBooking(4L, "NATFU-RESEND")).thenReturn(Optional.of(booking));
        when(bookings.claimEmail(12L)).thenReturn(0);
        EmailServiceImpl service =
                new EmailServiceImpl(
                        mailSender,
                        bookings,
                        mock(PaymentRepository.class),
                        mock(PaymentReceiptRepository.class),
                        mock(PDFService.class),
                        mock(SePayConfig.class),
                        executor);
        ResponseStatusException error =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.resendConfirmationEmail(4L, "NATFU-RESEND"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
        verifyNoInteractions(executor, mailSender);
    }

    private JavaMailSender mailSender;
    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        emailService = new EmailServiceImpl(mailSender,
                        mock(BookingRepository.class),
                        mock(PaymentRepository.class),
                        mock(PaymentReceiptRepository.class),
                        mock(PDFService.class),
                        mock(SePayConfig.class),
                        mock(ThreadPoolTaskExecutor.class));
        ReflectionTestUtils.setField(emailService, "fromEmail", "sender@natfu.test");
    }

    @Test
    void sendsOtpToRequestedRecipientUsingConfiguredSender() {
        // Kiểm tra: gửi OTP đúng người nhận và người gửi cấu hình.
        emailService.sendVerificationOtp("customer@natfu.test", "012345");

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();
        assertEquals("sender@natfu.test", message.getFrom());
        assertArrayEquals(new String[]{"customer@natfu.test"}, message.getTo());
        assertEquals("[NatfuTicket] Xác thực email", message.getSubject());
        assertNotNull(message.getText());
        assertTrue(message.getText().contains("012345"));
        assertTrue(message.getText().contains("5 phút"));
    }

    @Test
    void smtpFailureReturnsSafe503MessageAndPreservesCause() {
        // Kiểm tra: trả lỗi gửi mail an toàn và giữ nguyên nguyên nhân.
        MailSendException failure = new MailSendException("private-smtp-details");
        doThrow(failure).when(mailSender).send(any(SimpleMailMessage.class));

        ResponseStatusException result = assertThrows(ResponseStatusException.class,
                () -> emailService.sendVerificationOtp("customer@natfu.test", "012345"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, result.getStatusCode());
        assertEquals("Chưa thể gửi email OTP. Vui lòng yêu cầu gửi lại sau 60 giây.",
                result.getReason());
        assertSame(failure, result.getCause());
        assertFalse(result.getReason().contains("private-smtp-details"));
    }

    @Test
    void sendsPasswordResetOtpOnlyToRequestedEmailUsingConfiguredSender() {
        // Kiểm tra: gửi OTP đặt lại mật khẩu đúng người nhận.
        emailService.sendPasswordResetOtp("customer@natfu.test", "654321");
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        assertEquals("sender@natfu.test", captor.getValue().getFrom());
        assertArrayEquals(new String[]{"customer@natfu.test"}, captor.getValue().getTo());
        assertEquals("[NATFU Ticket] Mã OTP đặt lại mật khẩu", captor.getValue().getSubject());
        assertTrue(captor.getValue().getText().contains("654321"));
        assertTrue(captor.getValue().getText().contains("Mã OTP"));
        assertTrue(captor.getValue().getText().contains("chưa bị thay đổi"));
    }

    @Test
    void resetMailFailureReturns503WithoutExposingSmtpDetailsOrPassword() {
        // Kiểm tra: không lộ thông tin SMTP hoặc mật khẩu khi gửi mail lỗi.
        doThrow(new MailSendException("private-smtp-details 654321"))
                .when(mailSender).send(any(SimpleMailMessage.class));
        ResponseStatusException result = assertThrows(ResponseStatusException.class,
                () -> emailService.sendPasswordResetOtp("customer@natfu.test", "654321"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, result.getStatusCode());
        assertEquals("Chưa thể gửi email OTP. Vui lòng thử lại sau.", result.getReason());
        assertFalse(result.getReason().contains("private-smtp-details"));
        assertFalse(result.getReason().contains("654321"));
    }
}
