package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.RoleEnum;

import java.time.Instant;

public record AdminUserResponse(
        Long id,
        String email,
        String fullName,
        String phone,
        RoleEnum role,
        boolean active,
        boolean emailVerified,
        Instant createdAt) {}
