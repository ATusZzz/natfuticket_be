package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record HeroOrderRequest(
        @NotNull @Size(max = 20) List<@NotNull @Positive Long> previous,
        @NotNull @Size(max = 20) List<@NotNull @Positive Long> order) {}
