package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.*;

import java.time.Instant;

public record AdminBannerRequest(
        @Min(value = 0, message = "Giá trị tối thiểu là {value}.") Long version,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 160)
                String title,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 1024)
                String imageUrl,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 1024)
                String targetUrl,
        @NotNull(message = "Thông tin không được để trống.") Boolean enabled,
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 10000, message = "Giá trị tối đa là {value}.")
                Integer sortOrder,
        Instant startsAt,
        Instant endsAt,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
