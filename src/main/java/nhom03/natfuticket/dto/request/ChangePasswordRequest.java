package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "Mật khẩu hiện tại không được để trống.")
        String currentPassword,

        @NotBlank(message = "Mật khẩu mới không được để trống.")
        @Size(min = 8, max = 72, message = "Mật khẩu mới phải từ 8 đến 72 ký tự.")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*[0-9]).+$",
                message = "Mật khẩu mới phải có chữ hoa, chữ thường và số.")
        String newPassword,

        @NotBlank(message = "Mật khẩu xác nhận không được để trống.")
        @Size(max = 72, message = "Mật khẩu xác nhận không được vượt quá 72 ký tự.")
        String confirmPassword
) {
}
