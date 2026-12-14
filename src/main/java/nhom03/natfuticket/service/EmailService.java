package nhom03.natfuticket.service;

public interface EmailService {
    void sendPaymentConfirmationAsync(long bookingId);

    void sendVerificationOtp(String email, String otp);

    void sendPasswordResetOtp(String email, String otp);
}
