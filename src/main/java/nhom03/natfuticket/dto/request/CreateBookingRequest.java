package nhom03.natfuticket.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record CreateBookingRequest(
        @NotNull @Positive Long showId,
        @NotBlank @Size(max = 150) String contactName,
        @NotBlank @Email @Size(max = 254) String contactEmail,
        @NotBlank @Pattern(regexp = "(?:0[0-9]{9}|\\+84[0-9]{9})",
                message = "Số điện thoại gồm 10 chữ số, hoặc +84 và 9 chữ số.") String contactPhone,
        @NotEmpty @Size(max = 20) List<@Valid Item> items,
        @NotNull @DecimalMin("0") BigDecimal expectedTotalAmount
) {
    public record Item(@NotNull @Positive Long ticketTypeId, @NotNull @Positive Integer quantity) {}
}
