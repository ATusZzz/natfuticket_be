package nhom03.natfuticket.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record HeroSelectionRequest(@NotNull @Positive Long eventId) {}
