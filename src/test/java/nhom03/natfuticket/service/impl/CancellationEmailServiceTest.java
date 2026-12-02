package nhom03.natfuticket.service.impl;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.RefundRepository;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CancellationEmailServiceTest {
    @Test
    void sendsEscapedBookingDetailsAndRecordsSuccess() throws Exception {
        var jdbc = mock(JdbcTemplate.class);
        var refunds = mock(RefundRepository.class);
        var bookings = mock(BookingRepository.class);
        var sender = mock(JavaMailSender.class);
        var service = new CancellationEmailService(jdbc, refunds, bookings, sender);
        ReflectionTestUtils.setField(service, "from", "sender@example.invalid");
        when(jdbc.update(contains("status='SENDING'"), eq(7L))).thenReturn(1);
        var booking = new Booking();
        booking.setBookingId(1L);
        booking.setBookingCode("BK-1");
        booking.setContactName("An <test>");
        booking.setContactEmail("buyer@example.invalid");
        var event = new Event(); event.setTitle("Sự kiện");
        var show = new Show(); show.setEvent(event);
        var type = new TicketType(); type.setName("VIP"); type.setShow(show);
        var detail = new BookingDetail(); detail.setTicketType(type); booking.getDetails().add(detail);
        var receipt = new PaymentReceipt(); receipt.setBooking(booking);
        var refund = new Refund(); refund.setPaymentReceipt(receipt); refund.setAmount(new BigDecimal("1250000"));
        when(refunds.findWithReceipt(7L)).thenReturn(Optional.of(refund));
        when(bookings.findForReceipt(1L)).thenReturn(Optional.of(booking));
        var message = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(message);
        service.send(7L);
        verify(sender).send(message);
        String html = (String) message.getContent();
        assertTrue(html.contains("An &lt;test&gt;"));
        assertTrue(html.contains("Sự kiện"));
        assertTrue(html.contains("VIP"));
        assertTrue(html.contains("1.250.000 đ"));
        assertFalse(html.contains("{{"));
        verify(jdbc).update(contains("status='SENT'"), eq(7L));
    }

    @Test
    void doesNotSendWhenAlreadyClaimed() {
        var jdbc = mock(JdbcTemplate.class);
        var sender = mock(JavaMailSender.class);
        var service = new CancellationEmailService(jdbc, mock(RefundRepository.class), mock(BookingRepository.class), sender);
        service.send(7L);
        verifyNoInteractions(sender);
    }
}
