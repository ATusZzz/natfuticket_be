package nhom03.natfuticket.service;

import nhom03.natfuticket.enums.OtpPurposeEnum;

public interface OtpService {

    String generateOtp();

    void saveOtp(String email, String otp);

    boolean verifyOtp(String email, String otp);

    void deleteOtp(String email);

    void saveOtp(String email, String otp, OtpPurposeEnum purpose);

    boolean verifyOtp(String email, String otp, OtpPurposeEnum purpose);

    void deleteOtp(String email, OtpPurposeEnum purpose);
}
