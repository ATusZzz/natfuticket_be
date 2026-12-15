package nhom03.natfuticket.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CreateEventRequest(
        @NotBlank(message = "Tên sự kiện không được để trống.")
        @Size(max = 160, message = "Tên sự kiện không được vượt quá 160 ký tự.")
        String title,

        @NotNull(message = "Danh mục không được để trống.")
        Integer categoryId,

        String description,

        String thumbnailUrl,
        String bannerUrl,
        String seatingMapUrl,

        @NotBlank(message = "Trạng thái không được để trống.")
        @Pattern(regexp = "DRAFT|PENDING_REVIEW", message = "Trạng thái phải là DRAFT hoặc PENDING_REVIEW.")
        String status,

        @NotNull(message = "Thông tin địa điểm không được để trống.")
        @Valid
        VenueRequest venue,

        List<@Valid ShowRequest> shows
) {

    public record VenueRequest(
            @NotBlank(message = "Tên địa điểm không được để trống.")
            @Size(max = 160, message = "Tên địa điểm không được vượt quá 160 ký tự.")
            String name,

            @NotBlank(message = "Địa chỉ không được để trống.")
            @Size(max = 300, message = "Địa chỉ không được vượt quá 300 ký tự.")
            String address,

            @NotBlank(message = "Tỉnh/thành phố không được để trống.")
            @Size(max = 80, message = "Tỉnh/thành phố không được vượt quá 80 ký tự.")
            String city,

            @Min(value = 1, message = "Sức chứa phải lớn hơn 0.")
            Integer capacity
    ) {}

    public record ShowRequest(
            @NotBlank(message = "Tên suất diễn không được để trống.")
            @Size(max = 160, message = "Tên suất diễn không được vượt quá 160 ký tự.")
            String showName,

            @NotNull(message = "Thời gian bắt đầu suất diễn không được để trống.")
            Instant startTime,

            @NotNull(message = "Thời gian kết thúc suất diễn không được để trống.")
            Instant endTime,

            List<@Valid TicketTypeRequest> ticketTypes
    ) {}

    public record TicketTypeRequest(
            @NotBlank(message = "Tên loại vé không được để trống.")
            @Size(max = 100, message = "Tên loại vé không được vượt quá 100 ký tự.")
            String name,

            @Size(max = 2000, message = "Mô tả loại vé không được vượt quá 2000 ký tự.")
            String description,

            @NotNull(message = "Giá vé không được để trống.")
            @DecimalMin(value = "0", message = "Giá vé phải từ 0 trở lên.")
            @DecimalMax(value = "1000000000", message = "Giá vé không được vượt quá 1.000.000.000đ.")
            BigDecimal price,

            @NotNull(message = "Tổng số vé không được để trống.")
            @Min(value = 1, message = "Tổng số vé phải ít nhất là 1.")
            @Max(value = 1000000, message = "Tổng số vé không được vượt quá 1.000.000.")
            Integer totalQuantity,

            @NotNull(message = "Số vé tối đa mỗi đơn không được để trống.")
            @Min(value = 1, message = "Số vé tối đa mỗi đơn phải ít nhất là 1.")
            Integer maxPerOrder,

            @NotNull(message = "Thời gian mở bán không được để trống.")
            Instant saleStartAt,

            @NotNull(message = "Thời gian đóng bán không được để trống.")
            Instant saleEndAt,

            @Pattern(regexp = "#[0-9a-fA-F]{6}") String colorCode,
            @Size(max = 100) List<@NotNull @Valid ZoneRequest> zones
    ) {}

    public record ZoneRequest(@Size(min = 3, max = 100) @NotNull List<@NotNull @Valid Point> points) {
        @AssertTrue(message = "Vùng chọn không hợp lệ.")
        public boolean isValidShape() {
            if (points == null || points.size() < 3) return false;
            double area = 0;
            for (int i = 0; i < points.size(); i++) {
                Point a = points.get(i), b = points.get((i + 1) % points.size());
                if (a == null || b == null || a.x() == null || a.y() == null || b.x() == null || b.y() == null
                        || !Double.isFinite(a.x()) || !Double.isFinite(a.y())) return false;
                area += a.x() * b.y() - b.x() * a.y();
            }
            return Math.abs(area) > 0.0001;
        }
    }

    public record Point(@NotNull @DecimalMin("0") @DecimalMax("100") Double x,
                        @NotNull @DecimalMin("0") @DecimalMax("100") Double y) {}
}
