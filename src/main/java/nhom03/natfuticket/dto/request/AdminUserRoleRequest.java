package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import nhom03.natfuticket.enums.RoleEnum;

public record AdminUserRoleRequest(
        @NotNull(message = "Thông tin không được để trống.") RoleEnum role,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
