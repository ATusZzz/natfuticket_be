package nhom03.natfuticket.dto.response;

import java.time.Instant;
import java.util.Map;

public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> validationErrors
) {
    public static final String TECHNICAL_ERROR_MESSAGE = "Đã xảy ra lỗi";
}
