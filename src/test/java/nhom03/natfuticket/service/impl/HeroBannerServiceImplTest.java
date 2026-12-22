package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.HeroOrderRequest;
import nhom03.natfuticket.dto.response.HeroEventResponse;
import nhom03.natfuticket.dto.response.HeroSelectionResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.entity.Banner;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.repository.AdminEventRepository;
import nhom03.natfuticket.repository.BannerRepository;
import nhom03.natfuticket.repository.HeroBannerRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

class HeroBannerServiceImplTest {
    private final HeroBannerRepository hero = mock(HeroBannerRepository.class);
    private final BannerRepository banners = mock(BannerRepository.class);
    private final AdminEventRepository events = mock(AdminEventRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final HeroBannerServiceImpl service =
            new HeroBannerServiceImpl(hero, banners, events, audit);
    private final List<Long> ids = List.of(2L, 3L, 4L);

    private void selections() {
        when(hero.selected())
                .thenReturn(
                        ids.stream()
                                .map(
                                        id ->
                                                new HeroSelectionResponse(
                                                        id,
                                                        id,
                                                        "title",
                                                        "https://example.org/a",
                                                        true))
                                .toList());
    }

    @Test
    void usesFallbackOnlyWhenThereAreNoVisibleSelections() {
        var slide = new PublicBannerResponse(2L, "show", "https://example.org/photo", "/event");
        when(hero.visible()).thenReturn(List.of(slide));
        assertEquals(List.of(slide), service.visible());
        verify(hero, never()).fallback();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void fallbackCanBeEmpty(boolean available) {
        List<PublicBannerResponse> fallback =
                available
                        ? List.of(
                                new PublicBannerResponse(
                                        7L, "show", "https://example.org/photo", "/event"))
                        : List.of();
        when(hero.fallback()).thenReturn(fallback);
        assertEquals(fallback, service.visible());
        verify(hero).fallback();
        verifyNoInteractions(banners, audit);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "http://example.org/a",
                "https://someone@example.org/a",
                "/local.png",
                "invalid url"
            })
    void skipsInvalidCover(String cover) {
        when(events.findForUpdate(7L)).thenReturn(Optional.of(new Event()));
        when(hero.upcoming(7L))
                .thenReturn(Optional.of(new HeroEventResponse(7L, "show", cover, null)));
        assertEquals(
                HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> service.select(7L, 1L))
                        .getStatusCode());
        verifyNoInteractions(banners, audit);
    }

    @Test
    void expiredEventIsNotSelectable() {
        when(events.findForUpdate(7L)).thenReturn(Optional.of(new Event()));
        assertEquals(
                HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> service.select(7L, 1L))
                        .getStatusCode());
        verifyNoInteractions(banners, audit);
    }

    @Test
    void repeatedSelectionDoesNotCreateAnotherSlide() {
        var event = new Event();
        event.setSlug("show");
        when(events.findForUpdate(7L)).thenReturn(Optional.of(event));
        when(hero.upcoming(7L))
                .thenReturn(
                        Optional.of(
                                new HeroEventResponse(7L, "show", "https://example.org/a", null)));
        var existing = new Banner();
        existing.setEnabled(true);
        when(banners.findFirstByTargetUrlStartingWithOrderById(anyString()))
                .thenReturn(Optional.of(existing));
        service.select(7L, 1L);
        verify(banners, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @Test
    void malformedOrdersLeaveSelectionUntouched() {
        selections();
        for (var invalid : List.of(List.of(2L, 2L, 4L), List.of(2L, 3L), List.of(2L, 3L, 9L))) {
            assertEquals(
                    HttpStatus.BAD_REQUEST,
                    assertThrows(
                                    ResponseStatusException.class,
                                    () -> service.reorder(new HeroOrderRequest(ids, invalid), 1L))
                            .getStatusCode());
        }
        verifyNoInteractions(banners, audit);
    }

    @Test
    void unchangedOrderRequiresNoWrite() {
        selections();
        service.reorder(new HeroOrderRequest(ids, ids), 1L);
        verifyNoInteractions(banners, audit);
    }

    @Test
    void movingFirstToLastPersistsEveryPosition() {
        selections();
        var order = List.of(3L, 4L, 2L);
        var slides = List.of(new Banner(), new Banner(), new Banner());
        for (int i = 0; i < 3; i++)
            when(banners.findById(ids.get(i))).thenReturn(Optional.of(slides.get(i)));
        service.reorder(new HeroOrderRequest(ids, order), 1L);
        assertEquals(List.of(2, 0, 1), slides.stream().map(Banner::getSortOrder).toList());
        verify(banners).flush();
        verify(audit)
                .record(
                        eq(1L),
                        eq("BANNER"),
                        eq(3L),
                        eq("REORDER_HERO_EVENTS"),
                        anyString(),
                        eq(ids.toString()),
                        eq(order.toString()));
    }

    @Test
    void cannotRemoveManualBanner() {
        Banner b = new Banner();
        b.setTargetUrl("/other");
        b.setEnabled(true);
        when(banners.findForUpdate(4L)).thenReturn(Optional.of(b));
        assertEquals(
                HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.remove(4L, 1L))
                        .getStatusCode());
        assertTrue(b.getEnabled());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @CsvSource({"-1,10", "100001,10", "0,0", "0,51"})
    void invalidPaginationDoesNotQueryDatabase(int page, int size) {
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.upcoming("", page, size))
                        .getStatusCode());
        verifyNoInteractions(hero);
    }
}
