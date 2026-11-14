package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AdminEventReviewRequest(
        @NotBlank(message = "Thông tin không được để trống.")
                @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "PUBLISHED|REJECTED")
                String decision,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
