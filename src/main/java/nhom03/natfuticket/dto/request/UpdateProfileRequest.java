package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import nhom03.natfuticket.enums.GenderEnum;

import java.time.LocalDate;

public record UpdateProfileRequest(
        @NotBlank(message = "Họ tên không được để trống.")
        @Size(max = 150, message = "Họ tên không được vượt quá 150 ký tự.")
        String fullName,

        @Pattern(regexp = "^0[35789][0-9]{8}$",
                message = "Số điện thoại di động Việt Nam không hợp lệ.")
        String phone,

        @Past(message = "Ngày sinh phải trước ngày hiện tại.")
        LocalDate dateOfBirth,

        @NotNull(message = "Vui lòng chọn giới tính.")
        GenderEnum gender,

        boolean removeAvatar
) {
    public UpdateProfileRequest {
        if (fullName != null) {
            fullName = fullName.strip();
        }
        if (phone != null) {
            phone = phone.replaceAll("[\\s().-]", "");
            if (phone.startsWith("+84")) {
                phone = "0" + phone.substring(3);
            }
            if (phone.isBlank()) {
                phone = null;
            }
        }
    }
}
