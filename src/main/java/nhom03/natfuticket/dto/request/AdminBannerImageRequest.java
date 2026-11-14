package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotNull;

import org.springframework.web.multipart.MultipartFile;

public record AdminBannerImageRequest(
        @NotNull(message = "Thông tin không được để trống.") MultipartFile file) {}
