package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminBannerDeleteRequest(
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                Long version,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
