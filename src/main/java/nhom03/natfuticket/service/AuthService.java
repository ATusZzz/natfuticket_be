package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.OtpResponse;

public interface AuthService {

    OtpResponse register(RegisterRequest request);

    MessageResponse verifyOtp(VerifyOtpRequest request);

    OtpResponse resendOtp(ResendOtpRequest request);
}
