package nhom03.natfuticket.dto;

import jakarta.validation.Validation;
import nhom03.natfuticket.dto.request.CreateEventRequest.Point;
import nhom03.natfuticket.dto.request.CreateEventRequest.ZoneRequest;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ZoneRequestTest {
    @Test
    void acceptsPolygonInPercentageCoordinatesAndRejectsInvalidShapes() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(new ZoneRequest(List.of(new Point(0.0, 0.0), new Point(100.0, 0.0), new Point(50.0, 100.0)))).isEmpty());
            assertFalse(validator.validate(new ZoneRequest(List.of(new Point(0.0, 0.0), new Point(50.0, 50.0), new Point(100.0, 100.0)))).isEmpty());
            assertFalse(validator.validate(new ZoneRequest(List.of(new Point(-1.0, 0.0), new Point(30.0, 0.0), new Point(30.0, 30.0)))).isEmpty());
        }
    }
}
