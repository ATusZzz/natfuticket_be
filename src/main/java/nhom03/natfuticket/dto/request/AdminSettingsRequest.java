package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record AdminSettingsRequest(
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                Long version,
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 5, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 60, message = "Giá trị tối đa là {value}.")
                Integer ticketHoldMinutes,
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 1, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 20, message = "Giá trị tối đa là {value}.")
                Integer maxTicketsPerOrder,
        @NotNull(message = "Thông tin không được để trống.")
                @DecimalMin(value = "0", message = "Giá trị không được âm.")
                @DecimalMax(value = "30", message = "Giá trị tối đa là 30.")
                @Digits(
                        message = "Tối đa {integer} chữ số nguyên và {fraction} chữ số thập phân.",
                        integer = 2,
                        fraction = 2)
                BigDecimal platformFeePercent,
        @NotNull(message = "Thông tin không được để trống.") Boolean enableRefunds,
        @NotNull(message = "Thông tin không được để trống.")
                @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 720, message = "Giá trị tối đa là {value}.")
                Integer refundDeadlineHours,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 150)
                String platformName,
        @NotBlank(message = "Thông tin không được để trống.")
                @Email(message = "Địa chỉ email không hợp lệ.")
                @Size(message = "Tối đa {max} ký tự.", max = 254)
                String supportEmail,
        @NotBlank(message = "Thông tin không được để trống.")
                @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[+0-9 ()-]{6,20}")
                String supportPhone,
        @NotNull(message = "Thông tin không được để trống.") Boolean maintenanceMode,
        @NotBlank(message = "Thông tin không được để trống.")
                @Size(message = "Tối đa {max} ký tự.", max = 500)
                String reason) {}
