package nhom03.natfuticket.service;

import nhom03.natfuticket.service.impl.EmailServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

class EmailServiceTests {

    private JavaMailSender mailSender;
    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        emailService = new EmailServiceImpl(mailSender);
        ReflectionTestUtils.setField(emailService, "fromEmail", "sender@natfu.test");
    }

    @Test
    void sendsOtpToRequestedRecipientUsingConfiguredSender() {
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
