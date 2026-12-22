package nhom03.natfuticket.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.dto.response.CheckInProgressResponse;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.repository.OrganizerStatisticsRepository;
import nhom03.natfuticket.repository.StaffAssignmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffEventServiceTests {
    @Mock StaffAssignmentRepository assignments;
    @Mock OrganizerStatisticsRepository statistics;
    @InjectMocks StaffEventService service;

    @Test void onlyAssignedScheduleIsReturnedInShowOrder() {
        var event = new Event();
        event.setEventId(31L);
        event.setTitle("Đêm nhạc");
        var venue = new Venue();
        venue.setName("Nhà hát");
        for (long id : new long[]{9, 4}) {
            var show = new Show();
            show.setShowId(id);
            show.setStartTime(Instant.ofEpochSecond(id));
            show.setVenue(venue);
            event.getShows().add(show);
        }
        when(assignments.findAssignedEvents(8L)).thenReturn(List.of(event));
        var schedule = service.schedule(8L);
        assertEquals(31L, schedule.id());
        assertEquals(2, schedule.shows().size());
        assertEquals(4L, schedule.shows().getFirst().showId());
        assertThrows(ResponseStatusException.class, () -> service.schedule(7L));
        verifyNoInteractions(statistics);
    }

    @Test void assignmentRequiredBeforeReadingCounts() {
        var ex = assertThrows(ResponseStatusException.class, () -> service.progress(8L,31L));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        when(assignments.findAssignedEvents(8L)).thenReturn(List.of(new Event(), new Event()));
        assertThrows(ResponseStatusException.class, () -> service.schedule(8L));
        assertThrows(ResponseStatusException.class, () -> service.progress(8L, null));
        verifyNoInteractions(statistics);
    }

    @Test void progressIsScopedAndRoundedLikeOrganizer() {
        var event = new Event();
        event.setEventId(31L);
        when(assignments.findAssignedEvents(8L)).thenReturn(List.of(event));
        var totals = mock(OrganizerStatisticsRepository.CheckInTotals.class);
        when(statistics.findCheckInTotals(31L)).thenReturn(totals);
        when(totals.getValidTickets()).thenReturn(3L,0L);
        when(totals.getCheckedInTickets()).thenReturn(2L,0L);
        when(statistics.findShowCheckInTotals(31L,4L)).thenReturn(Optional.of(totals));
        assertEquals(new CheckInProgressResponse(3,2,1,67),service.progress(8L,null));
        assertEquals(new CheckInProgressResponse(0,0,0,0),service.progress(8L,4L));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.progress(8L,5L)).getStatusCode());
    }
}
