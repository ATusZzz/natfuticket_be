package nhom03.natfuticket.dto.response;

import java.time.Instant;

public record TicketQrResponse(String token, Instant expiresAt, Instant serverTime) {}
