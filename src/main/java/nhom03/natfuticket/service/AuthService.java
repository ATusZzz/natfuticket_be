package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.LoginRequest;
import nhom03.natfuticket.dto.request.ForgotPasswordRequest;
import nhom03.natfuticket.dto.request.ResetPasswordRequest;
import nhom03.natfuticket.dto.request.ChangePasswordRequest;
import nhom03.natfuticket.dto.response.LoginResponse;
import nhom03.natfuticket.dto.response.MeResponse;
import nhom03.natfuticket.dto.request.RegisterRequest;
import nhom03.natfuticket.dto.request.VerifyOtpRequest;
import nhom03.natfuticket.dto.request.ResendOtpRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.OtpResponse;

public interface AuthService {

    OtpResponse register(RegisterRequest request);

    MessageResponse verifyOtp(VerifyOtpRequest request);

    OtpResponse resendOtp(ResendOtpRequest request);

    LoginResponse login(LoginRequest request);

    String refreshAccessToken(String refreshToken);
    MeResponse me(Long accountId);

    void logout(String refreshToken);

    OtpResponse forgotPassword(ForgotPasswordRequest request);

    MessageResponse resetPassword(ResetPasswordRequest request);

    MessageResponse changePassword(Long accountId, ChangePasswordRequest request);
}
