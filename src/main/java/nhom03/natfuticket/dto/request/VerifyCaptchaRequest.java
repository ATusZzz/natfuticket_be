package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record VerifyCaptchaRequest(
        @Positive long showId,
        @NotBlank @Size(max = 2048) String token
) {}
