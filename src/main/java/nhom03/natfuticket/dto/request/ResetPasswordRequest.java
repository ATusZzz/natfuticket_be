package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record ResetPasswordRequest(
        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không hợp lệ.")
        @Size(max = 254, message = "Email không được vượt quá 254 ký tự.")
        String email,

        @NotBlank(message = "OTP không được để trống.")
        @Pattern(regexp = "^[0-9]{6}$", message = "OTP phải gồm đúng 6 chữ số.")
        String otp,

        @NotBlank(message = "Mật khẩu không được để trống.")
        @Size(min = 8, max = 72, message = "Mật khẩu phải từ 8 đến 72 ký tự.")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9]).+$",
                message = "Mật khẩu phải có chữ hoa, chữ thường và số."
        )
        String password,

        @NotBlank(message = "Mật khẩu xác nhận không được để trống.")
        @Size(max = 72, message = "Mật khẩu xác nhận không được vượt quá 72 ký tự.")
        String confirmation
) {
    public ResetPasswordRequest {
        if (email != null) {
            email = email.strip().toLowerCase(Locale.ROOT);
        }
    }
}
