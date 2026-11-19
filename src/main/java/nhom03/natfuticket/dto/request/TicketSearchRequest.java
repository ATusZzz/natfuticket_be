package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TicketSearchRequest(
        @Pattern(regexp = "VALID|USED|INACTIVE|ALL|") String status,
        @Size(max = 100) String q,
        @Min(0) Integer page,
        @Min(1) @Max(4) Integer size) {}
