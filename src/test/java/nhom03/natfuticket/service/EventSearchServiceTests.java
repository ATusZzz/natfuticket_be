package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.impl.EventSearchServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

class EventSearchServiceTests {

    private final EventRepository repository = mock(EventRepository.class);
    private final EventSearchService service = new EventSearchServiceImpl(repository, "Asia/Ho_Chi_Minh");

    @Test
    void normalizesVietnameseFiltersAndConvertsInclusiveDatesToInstantBounds() {
        // Kiểm tra: chuẩn hóa bộ lọc tiếng Việt và biên ngày theo múi giờ.
        var page = PageRequest.of(0, 8);
        var from = Instant.parse("2026-11-09T17:00:00Z");
        var until = Instant.parse("2026-11-12T17:00:00Z");
        when(repository.search("dem nhac", "ho chi minh", "music", "fee", null, false, false, from, until, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                "  ĐÊM   NHẠC  ", " Thành phố Hồ Chí Minh ", " music ", "fee",
                null, null, null,
                "2026-11-10", "2026-11-12", null, null
        ));

        verify(repository).search("dem nhac", "ho chi minh", "music", "fee", null, false, false, from, until, page);
    }

    @Test
    void usesConfiguredTimeZoneWhenOnlyEndDateIsProvided() {
        // Kiểm tra: dùng múi giờ cấu hình khi chỉ nhập ngày kết thúc.
        var utcService = new EventSearchServiceImpl(repository, "UTC");
        var page = PageRequest.of(0, 8);
        var until = Instant.parse("2026-11-13T00:00:00Z");
        when(repository.search("", "", "", "", null, false, false, null, until, page)).thenReturn(Page.empty(page));

        utcService.search(new EventSearchRequest(null, null, null, null, null, null, null, null, "2026-11-12", null, null));

        verify(repository).search("", "", "", "", null, false, false, null, until, page);
    }

    @Test
    void defaultsToFirstPageAndReturnsEmptyResultMetadata() {
        // Kiểm tra: dùng trang mặc định và trả metadata cho kết quả rỗng.
        var page = PageRequest.of(0, 8);
        when(repository.search("", "", "", "", null, true, false, null, null, page)).thenReturn(Page.empty(page));

        var response = service.search(new EventSearchRequest(null, null, null, null, null, null, null, null, null, null, null));

        assertEquals(0, response.page());
        assertEquals(8, response.size());
        assertEquals(0, response.total());
        assertFalse(response.hasMore());
        assertTrue(response.items().isEmpty());
    }

    @Test
    void mapsSlugAndStartTimeAndPreservesAnUnannouncedTicketPrice() {
        // Kiểm tra: ánh xạ slug, thời gian và giá vé chưa công bố.
        var row = mock(EventRepository.EventRow.class);
        when(row.getSlug()).thenReturn("natfu-live-concert");
        when(row.getStartsAt()).thenReturn("2026-11-10T12:30:00.000000Z");
        var page = PageRequest.of(1, 1);
        when(repository.search("", "", "", "", null, true, false, null, null, page))
                .thenReturn(new PageImpl<>(List.of(row), page, 3));

        var response = service.search(new EventSearchRequest(null, null, null, null, null, null, null, null, null, 1, 1));

        assertEquals(1, response.page());
        assertEquals(1, response.size());
        assertEquals(3, response.total());
        assertTrue(response.hasMore());
        assertEquals("natfu-live-concert", response.items().getFirst().slug());
        assertEquals(Instant.parse("2026-11-10T12:30:00Z"), response.items().getFirst().startsAt());
        assertNull(response.items().getFirst().priceFrom());
    }

    @Test
    void keepsBookableFilterWhenSearchingWithinExplicitDates() {
        // Kiểm tra: bộ lọc còn vé được áp dụng cùng khoảng ngày và phân trang.
        var page = PageRequest.of(1, 4);
        var from = Instant.parse("2026-11-09T17:00:00Z");
        var until = Instant.parse("2026-11-12T17:00:00Z");
        when(repository.search("", "", "", "", null, false, true, from, until, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(null, null, null, null, null, null, true,
                "2026-11-10", "2026-11-12", 1, 4));

        verify(repository).search("", "", "", "", null, false, true, from, until, page);
    }

    @Test
    void rejectsReversedDatesBeforeQueryingRepository() {
        // Kiểm tra: từ chối khoảng ngày đảo ngược trước khi truy vấn.
        var request = new EventSearchRequest(null, null, null, null, null, null, null, "2026-11-12", "2026-11-10", null, null);

        var error = assertThrows(ResponseStatusException.class, () -> service.search(request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.", error.getReason());
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsNonexistentCalendarDateBeforeQueryingRepository() {
        // Kiểm tra: từ chối ngày không tồn tại trước khi truy vấn.
        var request = new EventSearchRequest(null, null, null, null, null, null, null, null, "2026-02-30", null, null);

        var error = assertThrows(ResponseStatusException.class, () -> service.search(request));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Ngày kết thúc không hợp lệ.", error.getReason());
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void passesFeaturedFilterWithoutRequiringUpcoming(boolean featured) {
        // Kiểm tra: lọc nổi bật không bắt buộc upcoming.
        var page = PageRequest.of(0, 4);
        when(repository.search("", "", "", "", featured, true, false, null, null, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                null, null, null, null, featured, false, null, null, null, 0, 4
        ));

        verify(repository).search("", "", "", "", featured, true, false, null, null, page);
    }

    @Test
    void upcomingWithoutDatesUsesCurrentInstantAsLowerBound() {
        // Kiểm tra: dùng thời điểm hiện tại khi lọc upcoming không có ngày.
        var page = PageRequest.of(0, 4);
        when(repository.search(eq(""), eq(""), eq(""), eq(""), isNull(), eq(true), eq(false),
                any(Instant.class), isNull(), eq(page))).thenReturn(Page.empty(page));
        var before = Instant.now();

        service.search(new EventSearchRequest(
                null, null, null, null, null, true, null, null, null, 0, 4
        ));

        var after = Instant.now();
        var from = ArgumentCaptor.forClass(Instant.class);
        verify(repository).search(eq(""), eq(""), eq(""), eq(""), isNull(), eq(true), eq(false),
                from.capture(), isNull(), eq(page));
        assertFalse(from.getValue().isBefore(before));
        assertFalse(from.getValue().isAfter(after));
    }

    @Test
    void explicitDatesOverrideUpcomingAndCanFindPastEvents() {
        // Kiểm tra: ưu tiên ngày nhập để tìm sự kiện đã qua.
        var page = PageRequest.of(0, 8);
        var from = Instant.parse("2020-01-01T17:00:00Z");
        var until = Instant.parse("2020-01-03T17:00:00Z");
        when(repository.search("", "", "", "", true, false, false, from, until, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                null, null, null, null, true, true, null, "2020-01-02", "2020-01-03", null, null
        ));

        verify(repository).search("", "", "", "", true, false, false, from, until, page);
    }

    @Test
    void onlyAnEndDateAlsoOverridesUpcoming() {
        // Kiểm tra: ưu tiên ngày kết thúc thay cho upcoming.
        var page = PageRequest.of(0, 8);
        var until = Instant.parse("2020-01-03T17:00:00Z");
        when(repository.search("", "", "", "", null, false, false, null, until, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                null, null, null, null, null, true, null, null, "2020-01-03", null, null
        ));

        verify(repository).search("", "", "", "", null, false, false, null, until, page);
    }

    @Test
    void onlyAStartDateAlsoAllowsSearchingPastEvents() {
        // Kiểm tra: cho phép tìm quá khứ khi chỉ nhập ngày bắt đầu.
        var page = PageRequest.of(0, 8);
        var from = Instant.parse("2020-01-01T17:00:00Z");
        when(repository.search("", "", "", "", null, false, false, from, null, page))
                .thenReturn(Page.empty(page));

        service.search(new EventSearchRequest(
                null, null, null, null, null, null, null, "2020-01-02", null, null, null
        ));

        verify(repository).search("", "", "", "", null, false, false, from, null, page);
    }
}
