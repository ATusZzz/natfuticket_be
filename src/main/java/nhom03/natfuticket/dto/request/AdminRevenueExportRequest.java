package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record AdminRevenueExportRequest(
        @NotBlank(message = "Cần chọn loại báo cáo.")
                @Pattern(
                        regexp = "summary_by_event|transaction_details",
                        message = "Loại báo cáo không hợp lệ.")
                String type) {}
