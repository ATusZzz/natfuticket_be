package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

public record PaymentHistoryRequest(
        @Pattern(regexp = "PENDING|SUCCESS|FAILED|REVIEW_REQUIRED|") String status,
        @Min(0) Integer page,
        @Min(1) @Max(4) Integer size) {}
