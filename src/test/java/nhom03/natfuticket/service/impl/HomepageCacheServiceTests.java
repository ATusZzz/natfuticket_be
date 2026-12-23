package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.config.HomepageCacheProperties;
import nhom03.natfuticket.dto.request.AdminEventReviewRequest;
import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.request.HeroOrderRequest;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.dto.response.HeroEventResponse;
import nhom03.natfuticket.dto.response.HeroSelectionResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.entity.Banner;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

class HomepageCacheServiceTests {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ObjectMapper json = new ObjectMapper();
    private final HomepageCacheServiceImpl cache = create(true);

    private HomepageCacheServiceImpl create(boolean enabled) {
        return new HomepageCacheServiceImpl(
                redis,
                json,
                new HomepageCacheProperties(
                        enabled,
                        "test:home",
                        Duration.ofMinutes(5),
                        Duration.ofSeconds(30),
                        Duration.ofMinutes(30),
                        Duration.ofSeconds(2)),
                transactions);
    }

    @AfterEach
    void close() {
        cache.close();
    }

    private static Stream<EventSearchRequest> otherQueries() {
        return Stream.of(
                new EventSearchRequest(
                        "music", null, null, null, null, true, true, null, null, 0, 4),
                new EventSearchRequest(null, "Hue", null, null, null, true, true, null, null, 0, 4),
                new EventSearchRequest(
                        null, null, "sports", null, null, true, true, null, null, 0, 4),
                new EventSearchRequest(null, null, null, "fee", null, true, true, null, null, 0, 4),
                new EventSearchRequest(null, null, null, null, false, true, true, null, null, 0, 4),
                new EventSearchRequest(null, null, null, null, true, false, true, null, null, 0, 4),
                new EventSearchRequest(null, null, null, null, true, true, null, null, null, 0, 4),
                new EventSearchRequest(
                        null, null, null, null, true, true, true, "2025-01-01", null, 0, 4),
                new EventSearchRequest(
                        null, null, null, null, true, true, true, null, "2025-01-02", 0, 4),
                new EventSearchRequest(null, null, null, null, true, true, true, null, null, 1, 4),
                new EventSearchRequest(null, null, null, null, true, true, true, null, null, 0, 8));
    }

    @ParameterizedTest
    @MethodSource("otherQueries")
    void nonHomeFiltersNeverUseRedis(EventSearchRequest request) {
        var response = new EventSearchResponse(List.of(), 0, 4, 0, false);
        assertSame(response, cache.events(request, () -> response));
        verify(transactions).getTransaction(argThat(TransactionDefinition::isReadOnly));
        verifyNoInteractions(redis);
    }

    @Test
    void disabledSkipsReadsAndWrites() {
        var disabled = create(false);
        try {
            assertEquals(List.of(), disabled.banners(List::of));
            assertEquals(List.of(), disabled.categories(List::of));
            disabled.publicationChanged();
            verifyNoInteractions(redis);
        } finally {
            disabled.close();
        }
    }

    @Test
    void redisFailureDoesNotHideDatabaseErrorsOrRetryOnEveryRequest() {
        when(redis.opsForValue()).thenThrow(new IllegalStateException("offline"));
        assertEquals(List.of(), cache.categories(List::of));
        assertEquals(List.of(), cache.banners(List::of));
        var failure = new IllegalArgumentException("db");
        assertSame(
                failure,
                assertThrows(
                        IllegalArgumentException.class,
                        () ->
                                cache.banners(
                                        () -> {
                                            throw failure;
                                        })));
        verify(redis).opsForValue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void cachedBannersBypassBothRepositoryAndDatabaseTransaction() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        var value =
                List.of(
                        new PublicBannerResponse(
                                1L, "Đêm nhạc", "https://example.org/a", "/event"));
        when(ops.get("test:home:banners")).thenReturn(json.writeValueAsString(value));
        var repo = mock(HeroBannerRepository.class);
        var service =
                new HeroBannerServiceImpl(
                        repo,
                        mock(BannerRepository.class),
                        mock(AdminEventRepository.class),
                        mock(AdminAuditService.class));
        service.setHomepageCache(cache);
        assertEquals(value, service.visible());
        verifyNoInteractions(repo, transactions);
    }

    @Test
    void inventoryChangeOnlyEvictsHomeEventLists() {
        cache.inventoryChanged();
        verify(redis).delete(List.of("test:home:featured", "test:home:upcoming"));
        verifyNoMoreInteractions(redis);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLISHED", "REJECTED"})
    void publicationButNotRejectionInvalidatesAllThreeKeys(String decision) {
        var repo = mock(AdminEventRepository.class);
        var event = mock(Event.class, RETURNS_DEEP_STUBS);
        when(event.getStatus()).thenReturn(EventStatusEnum.PENDING_REVIEW);
        when(repo.findForUpdate(7L)).thenReturn(Optional.of(event));
        var service =
                new AdminEventServiceImpl(
                        repo, mock(AdminAuditLogRepository.class), mock(AdminAuditService.class));
        service.setHomepageCache(cache);
        service.review(7L, new AdminEventReviewRequest(decision, "review"), 1L);
        if (decision.equals("PUBLISHED"))
            verify(redis)
                    .delete(
                            List.of(
                                    "test:home:banners",
                                    "test:home:featured",
                                    "test:home:upcoming"));
        else verifyNoInteractions(redis);
    }

    @Test
    void selectionReorderingAndRemovalOnlyInvalidateBanners() {
        var hero = mock(HeroBannerRepository.class);
        var banners = mock(BannerRepository.class);
        var events = mock(AdminEventRepository.class);
        var service =
                new HeroBannerServiceImpl(hero, banners, events, mock(AdminAuditService.class));
        service.setHomepageCache(cache);
        Event event = new Event();
        event.setSlug("show");
        when(events.findForUpdate(7L)).thenReturn(Optional.of(event));
        String image = "https://example.org/photo";
        when(hero.upcoming(7L))
                .thenReturn(Optional.of(new HeroEventResponse(7L, "show", image, null)));
        service.select(7L, 1L);
        verify(redis).delete(List.of("test:home:banners"));
        var first = new Banner();
        first.setTargetUrl(HeroBannerRepository.LINK_PREFIX + "7&slug=show");
        first.setEnabled(true);
        when(hero.selected())
                .thenReturn(
                        List.of(
                                new HeroSelectionResponse(2L, 7L, "show", image, true),
                                new HeroSelectionResponse(3L, 8L, "next", image, true)));
        when(banners.findById(2L)).thenReturn(Optional.of(first));
        when(banners.findById(3L)).thenReturn(Optional.of(new Banner()));
        service.reorder(new HeroOrderRequest(List.of(2L, 3L), List.of(3L, 2L)), 1L);
        verify(redis, times(2)).delete(List.of("test:home:banners"));
        when(banners.findForUpdate(2L)).thenReturn(Optional.of(first));
        service.remove(2L, 1L);
        service.remove(2L, 1L);
        verify(redis, times(3)).delete(List.of("test:home:banners"));
        verifyNoMoreInteractions(redis);
    }
}
