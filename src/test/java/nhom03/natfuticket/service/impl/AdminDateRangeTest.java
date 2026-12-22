package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneId;

class AdminDateRangeTest {
    private final ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");

    @ParameterizedTest
    @CsvSource({
        "2024-02-30,2024-03-01",
        "2024-01-01,2025-01-01",
        "2025-02-01,2025-01-31",
        "2024-01-01,",
        ",2024-02-01",
        "01/01/2024,2024-01-02"
    })
    void rejectsInvalidReportPeriods(String from, String to) {
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(
                                ResponseStatusException.class,
                                () -> AdminDateRange.parse(from, to, zone, true))
                        .getStatusCode());
    }

    @Test
    void allowsExactly366VietnamDays() {
        var r = AdminDateRange.parse("2024-01-01", "2024-12-31", zone, true);
        assertEquals(Instant.parse("2023-12-31T17:00:00Z"), r.fromTime());
        assertEquals(Instant.parse("2024-12-31T17:00:00Z"), r.untilTime());
    }

    @Test
    void transactionSearchAllowsOpenBounds() {
        var r = AdminDateRange.parse(null, "2024-02-29", zone, false);
        assertNull(r.fromTime());
        assertEquals(Instant.parse("2024-02-29T17:00:00Z"), r.untilTime());
        assertNull(AdminDateRange.parse("2024-02-29", null, zone, false).untilTime());
    }
}
