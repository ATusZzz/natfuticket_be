package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.repository.EventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EventSearchServiceTests {

    private final EventRepository repository = mock(EventRepository.class);
    private final EventSearchService service = new EventSearchService(repository, "Asia/Ho_Chi_Minh");

    @Test
    void normalizesVietnameseFiltersAndConvertsInclusiveDatesToInstantBounds() {
        var page = PageRequest.of(0, 8);
        var from = Instant.parse("2026-11-09T17:00:00Z");
        var until = Instant.parse("2026-11-12T17:00:00Z");
        when(repository.search("dem nhac", "ho chi minh", "music", "fee", from, until, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                "  ĐÊM   NHẠC  ", " Thành phố Hồ Chí Minh ", " music ", "fee",
                "2026-11-10", "2026-11-12", null, null
        ));

        verify(repository).search("dem nhac", "ho chi minh", "music", "fee", from, until, page);
    }

    @Test
    void usesConfiguredTimeZoneWhenOnlyEndDateIsProvided() {
        var utcService = new EventSearchService(repository, "UTC");
        var page = PageRequest.of(0, 8);
        var until = Instant.parse("2026-11-13T00:00:00Z");
        when(repository.search("", "", "", "", null, until, page)).thenReturn(Page.empty(page));

        utcService.search(new EventSearchRequest(null, null, null, null, null, "2026-11-12", null, null));

        verify(repository).search("", "", "", "", null, until, page);
    }

    @Test
    void defaultsToFirstPageAndReturnsEmptyResultMetadata() {
        var page = PageRequest.of(0, 8);
        when(repository.search("", "", "", "", null, null, page)).thenReturn(Page.empty(page));

        var response = service.search(new EventSearchRequest(null, null, null, null, null, null, null, null));

        assertEquals(0, response.page());
        assertEquals(8, response.size());
        assertEquals(0, response.total());
        assertFalse(response.hasMore());
        assertTrue(response.items().isEmpty());
    }

    @Test
    void mapsSlugAndStartTimeAndPreservesAnUnannouncedTicketPrice() {
        var row = mock(EventRepository.EventRow.class);
        when(row.getSlug()).thenReturn("natfu-live-concert");
        when(row.getStartsAt()).thenReturn("2026-11-10T12:30:00.000000Z");
        var page = PageRequest.of(1, 1);
        when(repository.search("", "", "", "", null, null, page))
                .thenReturn(new PageImpl<>(List.of(row), page, 3));

        var response = service.search(new EventSearchRequest(null, null, null, null, null, null, 1, 1));

        assertEquals(1, response.page());
        assertEquals(1, response.size());
        assertEquals(3, response.total());
        assertTrue(response.hasMore());
        assertEquals("natfu-live-concert", response.items().getFirst().slug());
        assertEquals(Instant.parse("2026-11-10T12:30:00Z"), response.items().getFirst().startsAt());
        assertNull(response.items().getFirst().priceFrom());
    }

    @Test
    void rejectsReversedDatesBeforeQueryingRepository() {
        var request = new EventSearchRequest(null, null, null, null, "2026-11-12", "2026-11-10", null, null);

        var error = assertThrows(ResponseStatusException.class, () -> service.search(request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.", error.getReason());
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsNonexistentCalendarDateBeforeQueryingRepository() {
        var request = new EventSearchRequest(null, null, null, null, null, "2026-02-30", null, null);

        var error = assertThrows(ResponseStatusException.class, () -> service.search(request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Ngày kết thúc không hợp lệ.", error.getReason());
        verifyNoInteractions(repository);
    }
}
