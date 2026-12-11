package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.RejectedExecutionException;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.PDFService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.server.ResponseStatusException;

class EmailDeliveryTests {
  private final BookingRepository bookings = mock(BookingRepository.class);
  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final JavaMailSender sender = mock(JavaMailSender.class);
  private final PDFService pdf = mock(PDFService.class);
  private final ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
  private final SePayConfig config = mock(SePayConfig.class);
  private final EmailServiceImpl service =
      new EmailServiceImpl(
          sender, bookings, payments, mock(PaymentReceiptRepository.class), pdf, config, executor);
  private Booking booking;

  @BeforeEach
  void setup() {
    booking = PaymentTestFixtures.booking();
    booking.setStatus(BookingStatusEnum.CONFIRMED);
    booking.setBookingDate(Instant.now());
    booking.setSubtotal(new BigDecimal("100000"));
    booking.setPlatformFeeAmount(new BigDecimal("5000"));
    booking.getDetails().getFirst().setSubtotal(new BigDecimal("100000"));
    lenient().when(bookings.findForReceipt(7L)).thenReturn(Optional.of(booking));
    lenient().when(bookings.findOwnedBooking(4L, "NATFU-TEST")).thenReturn(Optional.of(booking));
    org.springframework.test.util.ReflectionTestUtils.setField(
        service, "fromEmail", "sender@example.invalid");
  }

  @Test
  void pdfFailureStoresPdfStageAndNeverSendsMail() {
    // Kiểm tra: lỗi PDF được lưu đúng bước và không gửi email thiếu tệp.
    when(bookings.claimEmail(7L)).thenReturn(1);
    when(pdf.createReceipt(any())).thenThrow(new IllegalStateException("test pdf failure"));
    assertDoesNotThrow(() -> service.sendPaymentConfirmationAsync(7L));
    verify(bookings).saveEmailResult(eq(7L), eq("FAILED"), eq("PDF"), anyString());
    verifyNoInteractions(sender);
    assertEquals(BookingStatusEnum.CONFIRMED, booking.getStatus());
  }

  @Test
  void alreadyClaimedDeliveryDoesNotRenderOrSendAgain() {
    // Kiểm tra: yêu cầu đã được nhận xử lý không tạo PDF hay gửi mail lần nữa.
    when(bookings.claimEmail(7L)).thenReturn(0);
    service.sendPaymentConfirmationAsync(7L);
    verifyNoInteractions(pdf, sender, executor);
  }

  @Test
  void resendRequiresOwnedBooking() {
    // Kiểm tra: không gửi lại email của đơn thuộc người khác.
    when(bookings.findOwnedBooking(99L, "NATFU-TEST")).thenReturn(Optional.empty());
    assertEquals(
        404,
        assertThrows(
                ResponseStatusException.class,
                () -> service.resendConfirmationEmail(99, "NATFU-TEST"))
            .getStatusCode()
            .value());
    verifyNoInteractions(executor, pdf, sender);
  }

  @Test
  void resendRequiresConfirmedBooking() {
    // Kiểm tra: đơn chưa xác nhận không được gửi email phát hành vé.
    booking.setStatus(BookingStatusEnum.PENDING);
    assertEquals(
        409,
        assertThrows(
                ResponseStatusException.class,
                () -> service.resendConfirmationEmail(4, "NATFU-TEST"))
            .getStatusCode()
            .value());
    verify(bookings, never()).claimEmail(anyLong());
    verifyNoInteractions(executor, pdf, sender);
  }

  @Test
  void saturatedExecutorStoresFailureAndReturns503() {
    // Kiểm tra: hàng đợi gửi mail đầy lưu lỗi và trả 503 cho yêu cầu gửi lại.
    when(bookings.claimEmail(7L)).thenReturn(1);
    doThrow(new RejectedExecutionException("test full queue"))
        .when(executor)
        .execute(any(Runnable.class));
    assertEquals(
        503,
        assertThrows(
                ResponseStatusException.class,
                () -> service.resendConfirmationEmail(4, "NATFU-TEST"))
            .getStatusCode()
            .value());
    verify(bookings).saveEmailResult(eq(7L), eq("FAILED"), eq("EMAIL"), anyString());
    verifyNoInteractions(pdf, sender);
  }

  @Test
  void resendSchedulesWorkBeforeSendingAndStoresSentWhenCompleted() throws Exception {
    // Kiểm tra: gửi lại trả quyền xử lý trước rồi mới cập nhật trạng thái SENT.
    when(bookings.claimEmail(7L)).thenReturn(1);
    when(pdf.createReceipt(any())).thenReturn(new byte[] {1, 2, 3});
    when(config.getFrontendUrl()).thenReturn("http://localhost:5180");
    when(sender.createMimeMessage())
        .thenReturn(new MimeMessage(Session.getInstance(new Properties())));
    var task = org.mockito.ArgumentCaptor.forClass(Runnable.class);
    service.resendConfirmationEmail(4, "NATFU-TEST");
    verify(executor).execute(task.capture());
    verifyNoInteractions(sender, pdf);
    task.getValue().run();
    verify(sender).send(any(MimeMessage.class));
    verify(bookings).saveEmailResult(7L, "SENT", null, null);
    assertEquals(BookingStatusEnum.CONFIRMED, booking.getStatus());
  }
}
