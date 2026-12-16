package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EventSearchRequest(
        @Size(max = 160, message = "Từ khóa tối đa 160 ký tự.")
        String q,

        @Size(max = 80, message = "Tên khu vực tối đa 80 ký tự.")
        String city,

        @Size(max = 120, message = "Mã danh mục tối đa 120 ký tự.")
        String category,

        @Pattern(regexp = "free|fee", message = "Loại vé phải là free hoặc fee.")
        String ticketType,

        Boolean featured,

        Boolean upcoming,
        Boolean bookable,

        @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}",
                message = "Ngày bắt đầu phải theo định dạng YYYY-MM-DD.")
        String from,

        @Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}",
                message = "Ngày kết thúc phải theo định dạng YYYY-MM-DD.")
        String to,

        @Min(0) @Max(100_000)
        Integer page,

        @Min(1) @Max(50)
        Integer size
) {
}
