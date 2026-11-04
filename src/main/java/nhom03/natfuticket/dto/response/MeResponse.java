package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.RoleEnum;

public record MeResponse(
        Long accountId,
        Long userId,
        String email,
        RoleEnum role,
        String fullName,
        String phone,
        String avatarUrl
) {
}
