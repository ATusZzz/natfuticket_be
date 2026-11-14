package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminUserStatusRequest(
        @NotNull(message = "Thông tin không được để trống.") Boolean active,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
