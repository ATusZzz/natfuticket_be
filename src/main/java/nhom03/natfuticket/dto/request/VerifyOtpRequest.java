package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record VerifyOtpRequest(

        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không hợp lệ.")
        @Size(max = 254,
                message = "Email không được vượt quá 254 ký tự.")
        String email,

        @NotBlank(message = "OTP không được để trống.")
        @Pattern(
                regexp = "^[0-9]{6}$",
                message = "OTP phải gồm đúng 6 chữ số."
        )
        String otp

) {

    public VerifyOtpRequest {
        if (email != null) {
            email = email.strip().toLowerCase(Locale.ROOT);
        }
    }
}
