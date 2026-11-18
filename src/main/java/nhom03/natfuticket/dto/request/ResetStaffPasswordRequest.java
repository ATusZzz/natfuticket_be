package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ResetStaffPasswordRequest(
        @NotBlank(message = "Vui lòng nhập mật khẩu mới.")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)\\S{8,72}$", message = "Mật khẩu cần 8–72 ký tự, gồm chữ hoa, chữ thường và chữ số; không có khoảng trắng.")
        String newPassword,

        @NotBlank(message = "Vui lòng xác nhận mật khẩu mới.")
        String confirmPassword
) {}
