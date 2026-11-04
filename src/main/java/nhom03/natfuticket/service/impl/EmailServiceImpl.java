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

@Service
@RequiredArgsConstructor
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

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
