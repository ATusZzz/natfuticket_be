package nhom03.natfuticket.dto.response;

import java.time.Instant;

public record OtpResponse(
        String message,
        String email,
        Instant expiresAt,
        Instant resendAt
) {
}
