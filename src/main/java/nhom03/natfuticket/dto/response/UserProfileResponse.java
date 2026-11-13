package nhom03.natfuticket.dto.response;

import nhom03.natfuticket.enums.GenderEnum;

import java.time.LocalDate;

public record UserProfileResponse(
        Long userId,
        String email,
        String fullName,
        String phone,
        LocalDate dateOfBirth,
        GenderEnum gender,
        String avatarUrl
) {
}
