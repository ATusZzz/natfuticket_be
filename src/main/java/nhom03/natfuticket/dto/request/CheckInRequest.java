package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/** A check-in can originate from a rotating QR token or a manually entered ticket code. */
public record CheckInRequest(@NotNull Long eventId, Long showId, String ticketCode, String qrToken) {
    @AssertTrue(message = "Vui lòng cung cấp mã QR hoặc mã vé.")
    public boolean isTicketReferencePresent() {
        return (qrToken != null && !qrToken.isBlank()) || (ticketCode != null && !ticketCode.isBlank());
    }
}
