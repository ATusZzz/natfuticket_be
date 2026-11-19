package nhom03.natfuticket.dto.response;

import java.util.List;
import java.util.Map;

public record TicketPageResponse(
        List<TicketSummaryResponse> items,
        long total,
        int page,
        int size,
        boolean hasMore,
        Map<String, Long> statusCounts) {}
