package nhom03.natfuticket.service.impl;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.time.temporal.ChronoUnit;

record AdminDateRange(LocalDate from, LocalDate to, Instant fromTime, Instant untilTime) {
    static AdminDateRange parse(String from, String to, ZoneId zone, boolean report) {
        try {
            LocalDate start = from == null ? null : LocalDate.parse(from);
            LocalDate end = to == null ? null : LocalDate.parse(to);
            if (report && start == null && end == null) {
                start = LocalDate.now(zone).withDayOfMonth(1);
                end = start.withDayOfMonth(start.lengthOfMonth());
            }
            if ((report && (start == null || end == null))
                    || (start != null && end != null && start.isAfter(end))) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Cần khoảng ngày hợp lệ, ngày bắt đầu không sau ngày kết thúc.");
            }
            if (report && ChronoUnit.DAYS.between(start, end) > 365)
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Mỗi báo cáo tối đa 366 ngày.");
            return new AdminDateRange(
                    start,
                    end,
                    start == null ? null : start.atStartOfDay(zone).toInstant(),
                    end == null ? null : end.plusDays(1).atStartOfDay(zone).toInstant());
        } catch (DateTimeException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Ngày phải hợp lệ và theo định dạng YYYY-MM-DD.");
        }
    }
}
