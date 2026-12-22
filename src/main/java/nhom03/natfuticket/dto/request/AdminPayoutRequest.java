package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;

public final class AdminPayoutRequest {
    private AdminPayoutRequest() {}

    public record Create(@NotNull @Positive Long eventId, @NotBlank String preview) {}

    public record Decision(
            @NotNull @PositiveOrZero Long revision,
            @Size(max = 500) String reason,
            Boolean verified,
            String preview) {}

    public record Confirm(
            @NotNull @Positive Long revision,
            @NotBlank
                    @Pattern(
                            regexp = "[a-zA-Z0-9._/-]{1,100}",
                            message = "Mã giao dịch không hợp lệ.")
                    String bankTransactionCode,
            @NotNull @PastOrPresent Instant transferredAt,
            @NotNull @Positive @Digits(integer = 17, fraction = 0) BigDecimal actualAmount,
            @NotNull @AssertTrue Boolean verified,
            @Size(max = 500) String notes) {}
}
