package nhom03.natfuticket.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.entity.Category;
import nhom03.natfuticket.repository.CategoryRepository;
import nhom03.natfuticket.service.HomepageCacheService;
import nhom03.natfuticket.service.HomepageCacheService.Section;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@EnabledIfSystemProperty(named = "natfu.test.homecache", matches = "true")
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:postgresql://127.0.0.1:${natfu.test.pgport:55482}/natfu_ticket_dev_nwte",
            "spring.datasource.username=natfu_verify",
            "spring.datasource.password=",
            "spring.data.redis.url=redis://127.0.0.1:${natfu.test.redisport:56382}",
            "spring.config.import=",
            "spring.mail.username=test@example.invalid",
            "spring.mail.password=test-only",
            "cloudinary.cloud-name=test-only",
            "cloudinary.api-key=test-only",
            "cloudinary.api-secret=test-only",
            "app.jwt.secret.access=home-tests-only-access-key-at-least-32-bytes",
            "app.jwt.secret.refresh=home-tests-only-refresh-key-at-least-32-bytes",
            "spring.jpa.show-sql=false",
            "app.homepage-cache.enabled=true",
            "app.homepage-cache.timeout=2s",
            "app.homepage-cache.banner-ttl=5m",
            "app.homepage-cache.event-ttl=30s"
        })
@AutoConfigureMockMvc
class HomepageCacheIntegrationTests {
    private static final String PREFIX = "test:home:" + UUID.randomUUID();
    private static final String CATEGORIES = PREFIX + ":categories";
    private static final String BANNER = PREFIX + ":banners";
    private static final String FEATURED = PREFIX + ":featured";
    private static final String UPCOMING = PREFIX + ":upcoming";
    private static final String HERO = "/api/banners?source=events";
    private static final String EVENTS = "/api/events?upcoming=true&bookable=true&page=0&size=4";
    @Autowired CategoryRepository categories;
    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;
    @Autowired HomepageCacheService cache;
    @Autowired TransactionTemplate tx;

    @DynamicPropertySource
    static void isolate(DynamicPropertyRegistry registry) {
        registry.add("app.homepage-cache.prefix", () -> PREFIX);
    }

    @AfterEach
    void clean() {
        redis.delete(List.of(BANNER, FEATURED, UPCOMING, CATEGORIES, PREFIX + ":otp"));
    }

    private String read(String url) throws Exception {
        return mvc.perform(get(url))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Test
    void categoriesUseOwnKeyAndReloadAfterCommittedChanges() throws Exception {
        String url = "/api/categories";
        String original = read(url);
        long ttl = redis.getExpire(CATEGORIES, TimeUnit.SECONDS);
        assertTrue(ttl > 0 && ttl <= 1800);
        assertEquals(original, read(url));
        cache.categories(() -> fail("unexpected category query"));
        cache.publicationChanged();
        assertTrue(redis.hasKey(CATEGORIES));
        redis.opsForValue().set(CATEGORIES, "[{}]");
        assertEquals(original, read(url));
        assertEquals(original, redis.opsForValue().get(CATEGORIES));

        String slug = "qa-" + UUID.randomUUID();
        Category item = new Category();
        item.setName("Cache test");
        item.setSlug(slug);
        redis.opsForValue().set(BANNER, "[]");
        categories.saveAndFlush(item);
        try {
            assertFalse(redis.hasKey(CATEGORIES));
            assertTrue(read(url).contains(slug));
            tx.executeWithoutResult(s -> {
                var managed = categories.findById(item.getCategoryId()).orElseThrow();
                managed.setIsActive(false);
                categories.flush();
                assertTrue(redis.hasKey(CATEGORIES));
                s.setRollbackOnly();
            });
            assertTrue(redis.hasKey(CATEGORIES));
            item.setName("Updated " + slug);
            categories.saveAndFlush(item);
            assertTrue(read(url).contains(item.getName()));
            item.setIsActive(false);
            categories.saveAndFlush(item);
            assertEquals(original, read(url));
        } finally {
            categories.deleteById(item.getCategoryId());
        }
        assertFalse(redis.hasKey(CATEGORIES));
        assertTrue(redis.hasKey(BANNER));
    }

    @Test
    void allThreeUrlsRoundTripWithoutChangingJson() throws Exception {
        for (var url : List.of(HERO, EVENTS, EVENTS + "&featured=true")) {
            String first = read(url);
            assertEquals(first, read(url));
        }
        for (var key : List.of(BANNER, FEATURED, UPCOMING)) {
            long ttl = redis.getExpire(key, TimeUnit.MILLISECONDS);
            assertTrue(ttl > 0 && ttl <= (key.equals(BANNER) ? 300000 : 30000));
            assertFalse(redis.opsForValue().get(key).startsWith("loading:"));
        }
        redis.opsForValue().set(PREFIX + ":otp", "keep");
        tx.executeWithoutResult(
                s -> {
                    cache.invalidateAfterCommit(Section.BANNERS);
                    assertTrue(redis.hasKey(BANNER));
                });
        assertFalse(redis.hasKey(BANNER));
        assertTrue(redis.hasKey(FEATURED));
        assertTrue(redis.hasKey(UPCOMING));
        cache.publicationChanged();
        assertFalse(redis.hasKey(FEATURED));
        assertFalse(redis.hasKey(UPCOMING));
        assertEquals("keep", redis.opsForValue().get(PREFIX + ":otp"));
    }

    @Test
    void rollbackAndUncommittedReadsDoNotPolluteCache() {
        redis.opsForValue().set(BANNER, "[]");
        var unsaved = List.of(new PublicBannerResponse(1L, "draft", "a", "b"));
        tx.executeWithoutResult(
                s -> {
                    cache.publicationChanged();
                    assertEquals(unsaved, cache.banners(() -> unsaved));
                    s.setRollbackOnly();
                });
        assertEquals("[]", redis.opsForValue().get(BANNER));
    }

    @Test
    void invalidationDuringReadPreventsStaleWrite() {
        var fresh = List.of(new PublicBannerResponse(2L, "new", "a", "b"));
        cache.banners(
                () -> {
                    cache.invalidateAfterCommit(Section.BANNERS);
                    return List.of();
                });
        assertFalse(redis.hasKey(BANNER));
        assertEquals(fresh, cache.banners(() -> fresh));
        assertEquals(fresh, cache.banners(() -> fail("unexpected database load")));
    }

    @Test
    void invalidJsonRecoversAndUnrelatedQueriesAreExcluded() throws Exception {
        redis.opsForValue().set(BANNER, "bad-json");
        assertEquals(read(HERO), redis.opsForValue().get(BANNER));
        read(EVENTS + "&q=test");
        assertFalse(redis.hasKey(UPCOMING));
        read("/api/banners");
        assertFalse(redis.hasKey(FEATURED));
    }
}
