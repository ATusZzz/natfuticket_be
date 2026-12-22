package nhom03.natfuticket.service.impl;

import lombok.Setter;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;

import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.EventSearchService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;

@Service
public class EventSearchServiceImpl implements EventSearchService {
    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;


    private final EventRepository eventRepository;
    private final ZoneId eventZone;

    public EventSearchServiceImpl(
            EventRepository eventRepository,
            @Value("${app.events.time-zone}") String timeZone
    ) {
        this.eventRepository = eventRepository;
        this.eventZone = ZoneId.of(timeZone);
    }

    @Override
    public EventSearchResponse search(EventSearchRequest request) {
        return homepageCache.events(request, () -> loadResults(request));
    }

    private EventSearchResponse loadResults(EventSearchRequest request) {
        LocalDate from = parseDay(request.from(), "Ngày bắt đầu");
        LocalDate to = parseDay(request.to(), "Ngày kết thúc");

        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc."
            );
        }

        Instant fromTime = from == null ? null : from.atStartOfDay(eventZone).toInstant();
        Instant untilTime = to == null ? null : to.plusDays(1).atStartOfDay(eventZone).toInstant();

        // Không lọc ngày thì chỉ hiện sự kiện chưa kết thúc.
        boolean onlyActive = from == null && to == null;

        boolean bookable = Boolean.TRUE.equals(request.bookable());
        if (Boolean.TRUE.equals(request.upcoming()) && (onlyActive || bookable)) {
            Instant now = Instant.now();
            if (fromTime == null || fromTime.isBefore(now)) fromTime = now;
        }

        int page = request.page() == null ? 0 : request.page();
        int size = request.size() == null ? 8 : request.size();

        var result = eventRepository.search(
                normalize(request.q()),
                normalize(request.city()).replaceFirst("^(thanh pho |tinh |tp[.] *|tp )", ""),
                request.category() == null ? "" : request.category().strip(),
                request.ticketType() == null ? "" : request.ticketType(),
                request.featured(),
                onlyActive,
                bookable,
                fromTime,
                untilTime,
                PageRequest.of(page, size)
        );

        var items = result.getContent().stream()
                .map(row -> new EventSearchResponse.Item(
                        row.getId(),
                        row.getSlug(),
                        row.getTitle(),
                        row.getThumbnailUrl(),
                        row.getCategorySlug(),
                        row.getCategoryName(),
                        Instant.parse(row.getStartsAt()),
                        row.getVenueName(),
                        row.getCity(),
                        row.getPriceFrom()
                ))
                .toList();

        return new EventSearchResponse(
                items, page, size, result.getTotalElements(), result.hasNext()
        );
    }

    private static LocalDate parseDay(String value, String label) {
        if (value == null) {
            return null;
        }

        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + " không hợp lệ.");
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }

        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("[\\u0300-\\u036F]", "")
                .toLowerCase(Locale.ROOT)
                .replace('đ', 'd')
                .replaceAll("\\s+", " ")
                .strip();
    }
}
