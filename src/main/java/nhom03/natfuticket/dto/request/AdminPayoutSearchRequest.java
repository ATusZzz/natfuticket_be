package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.*;

public record AdminPayoutSearchRequest(
        @Size(max = 160) String q,
        @Pattern(regexp = "READY|BLOCKED|PENDING|PROCESSING|COMPLETED|REJECTED|OPEN|CANDIDATE")
                String status,
        String from,
        String to,
        @Min(0) @Max(100000) Integer page,
        @Min(1) @Max(50) Integer size) {}
