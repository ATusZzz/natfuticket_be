package nhom03.natfuticket.dto.request;
import jakarta.validation.constraints.*; public record CheckInRequest(@NotNull Long eventId, Long showId, @NotBlank String ticketCode) {}
