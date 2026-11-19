package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record TicketDetailResponse(
        TicketSummaryResponse ticket,
        String bookingCode,
        String holderEmail,
        String holderPhone,
        String venueAddress,
        BigDecimal unitPrice,
        Instant checkInTime) {}
