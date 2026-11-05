package nhom03.natfuticket.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnore;

// Kết quả nội bộ; controller trả OtpResponse hoặc MessageResponse cho FE.
public record LoginResponse(
        @JsonIgnore String accessToken,
        @JsonIgnore String refreshToken,
        OtpResponse otpResponse
) {
}
