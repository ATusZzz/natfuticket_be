package nhom03.natfuticket.service;

import java.util.Comparator;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.CheckInProgressResponse;
import nhom03.natfuticket.dto.response.StaffEventResponse;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.repository.OrganizerStatisticsRepository;
import nhom03.natfuticket.repository.StaffAssignmentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffEventService {
    private final StaffAssignmentRepository assignments;
    private final OrganizerStatisticsRepository statistics;

    public Event requireAssignedEvent(Long accountId) {
        var events = assignments.findAssignedEvents(accountId);
        if (events.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Tài khoản chưa được phân công sự kiện. Vui lòng liên hệ nhà tổ chức.");
        }
        if (events.size() != 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Tài khoản đang gắn với nhiều sự kiện. Vui lòng liên hệ nhà tổ chức để kiểm tra.");
        }
        return events.getFirst();
    }

    public StaffEventResponse schedule(Long accountId) {
        var event = requireAssignedEvent(accountId);
        var shows = event.getShows().stream()
                .sorted(Comparator.comparing(Show::getStartTime).thenComparing(Show::getShowId))
                .map(s -> new StaffEventResponse.Slot(s.getShowId(), s.getShowName(), s.getStartTime(),
                        s.getEndTime(), s.getVenue().getName(), s.getVenue().getCity(), s.getStatus()))
                .toList();
        return new StaffEventResponse(event.getEventId(), event.getTitle(), event.getThumbnailUrl(),
                event.getStartDate(), event.getEndDate(), event.getStatus(), shows);
    }

    public CheckInProgressResponse progress(Long accountId, Long showId) {
        Long eventId = requireAssignedEvent(accountId).getEventId();
        var totals = showId == null ? statistics.findCheckInTotals(eventId)
                : statistics.findShowCheckInTotals(eventId, showId).orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Suất diễn không thuộc sự kiện được phân công."));
        return CheckInProgressResponse.of(totals.getValidTickets(), totals.getCheckedInTickets());
    }
}
