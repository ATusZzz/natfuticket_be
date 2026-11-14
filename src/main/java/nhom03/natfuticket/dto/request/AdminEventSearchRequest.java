package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AdminEventSearchRequest(
        @Size(message = "Tối đa {max} ký tự.", max = 160) String q,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "DRAFT|PENDING_REVIEW|PUBLISHED|REJECTED|CANCELLED|COMPLETED")
                String status,
        @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 100000, message = "Giá trị tối đa là {value}.")
                Integer page,
        @Min(value = 1, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 50, message = "Giá trị tối đa là {value}.")
                Integer size) {}
