package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record RegisterRequest(

        @NotBlank(message = "Họ tên không được để trống.")
        @Size(min = 2, max = 150,
                message = "Họ tên phải từ 2 đến 150 ký tự.")
        String fullName,

        @NotBlank(message = "Email không được để trống.")
        @Email(message = "Email không hợp lệ.")
        @Size(max = 254,
                message = "Email không được vượt quá 254 ký tự.")
        String email,

        @NotBlank(message = "Số điện thoại không được để trống.")
        @Pattern(
                regexp = "^\\+?[0-9]{9,15}$",
                message = "Số điện thoại phải gồm 9 đến 15 chữ số, có thể bắt đầu bằng +."
        )
        String phone,

        @NotBlank(message = "Mật khẩu không được để trống.")
        @Size(min = 8, max = 72,
                message = "Mật khẩu phải từ 8 đến 72 ký tự.")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9]).+$",
                message = "Mật khẩu phải có chữ hoa, chữ thường và số."
        )
        String password,

        @NotBlank(message = "Mật khẩu xác nhận không được để trống.")
        @Size(max = 72,
                message = "Mật khẩu xác nhận không được vượt quá 72 ký tự.")
        String confirmation

) {

    public RegisterRequest {
        if (fullName != null) {
            fullName = fullName.strip();
        }

        if (email != null) {
            email = email.strip().toLowerCase(Locale.ROOT);
        }

        if (phone != null) {
            phone = phone.replaceAll("[\\s().-]", "");
        }
    }
}
