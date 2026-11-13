package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelEventRequest(
        @NotBlank(message = "Vui lòng nhập lý do hủy sự kiện.")
        @Size(max = 500, message = "Lý do hủy sự kiện không được vượt quá 500 ký tự.")
        String reason
) {}

