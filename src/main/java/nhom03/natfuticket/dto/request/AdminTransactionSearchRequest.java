package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.*;

public record AdminTransactionSearchRequest(
        @Size(message = "Tối đa {max} ký tự.", max = 160) String q,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "PENDING|SUCCESS|FAILED")
                String status,
        @Size(message = "Tối đa {max} ký tự.", max = 30) String method,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String from,
        @Pattern(
                        message = "Giá trị không đúng định dạng cho phép.",
                        regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}")
                String to,
        @Min(value = 0, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 100000, message = "Giá trị tối đa là {value}.")
                Integer page,
        @Min(value = 1, message = "Giá trị tối thiểu là {value}.")
                @Max(value = 50, message = "Giá trị tối đa là {value}.")
                Integer size) {}
