package nhom03.natfuticket.dto.request;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateStaffRequest(
        @NotBlank(message = "Vui lòng nhập họ tên.")
        @Size(min = 2, max = 150, message = "Họ tên cần từ 2 đến 150 ký tự.")
        String fullName,

        @NotBlank(message = "Vui lòng nhập email.")
        @Email(message = "Email không đúng định dạng.")
        String email,

        @NotBlank(message = "Vui lòng nhập số điện thoại.")
        @Pattern(regexp = "^0[35789][0-9]{8}$", message = "Số điện thoại phải gồm 10 chữ số Việt Nam hợp lệ.")
        String phone,

        @NotBlank(message = "Vui lòng nhập mật khẩu ban đầu.")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)\\S{8,72}$", message = "Mật khẩu cần 8–72 ký tự, gồm chữ hoa, chữ thường và chữ số; không có khoảng trắng.")
        String password
) {
    public CreateStaffRequest {
        if (fullName != null) fullName = fullName.trim();
        if (email != null) email = email.trim().toLowerCase();
        if (phone != null) {
            phone = phone.replaceAll("[\\s().-]", "");
            if (phone.startsWith("+84")) phone = "0" + phone.substring(3);
        }
    }
}
