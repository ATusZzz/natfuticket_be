package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Pattern;

public record AdminRevenueRequest(
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String from,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String to,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String startDate,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String endDate,
        @Pattern(regexp = "all|demo|live", message = "Nguồn giao dịch không hợp lệ.")
                String source) {
    public String filterSource() {
        return source == null ? "all" : source;
    }

    public AdminRevenueRequest(String from, String to) {
        this(from, to, null, null, null);
    }
}
