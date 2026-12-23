package nhom03.natfuticket.service.impl;

import jakarta.annotation.PreDestroy;

import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.config.HomepageCacheProperties;
import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.CategoryResponse;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.logging.TransactionLog;
import nhom03.natfuticket.service.HomepageCacheService;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

@Slf4j
@Service
@EnableConfigurationProperties(HomepageCacheProperties.class)
public class HomepageCacheServiceImpl implements HomepageCacheService {
    private static final TypeReference<List<PublicBannerResponse>> BANNERS =
            new TypeReference<>() {};
    private static final TypeReference<List<CategoryResponse>> CATEGORIES =
            new TypeReference<>() {};
    private static final TypeReference<EventSearchResponse> EVENTS = new TypeReference<>() {};
    // The short-lived placeholder is also the write token. DEL revokes a fill already in flight.
    private static final String LOADING = "loading:";
    private static final DefaultRedisScript<Long> PUBLISH =
            new DefaultRedisScript<>(
                    """
                    if redis.call('get', KEYS[1]) ~= ARGV[1] then return 0 end
                    redis.call('psetex', KEYS[1], ARGV[2], ARGV[3])
                    return 1
                    """,
                    Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final HomepageCacheProperties settings;
    private final TransactionTemplate reads;
    // Bound waiting on the shared Redis client without changing OTP or CAPTCHA timeouts.
    private final ExecutorService io =
            new ThreadPoolExecutor(
                    0,
                    16,
                    30,
                    TimeUnit.SECONDS,
                    new SynchronousQueue<>(),
                    Thread.ofVirtual().name("home-cache-", 0).factory());
    private final AtomicLong retryAt = new AtomicLong();
    private final ConcurrentMap<Section, Object> pendingDeletes = new ConcurrentHashMap<>();

    public HomepageCacheServiceImpl(
            StringRedisTemplate redis,
            ObjectMapper json,
            HomepageCacheProperties settings,
            PlatformTransactionManager transactions) {
        this.redis = redis;
        this.json = json;
        this.settings = settings;
        this.reads = new TransactionTemplate(transactions);
        reads.setReadOnly(true);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmConnection() {
        if (!settings.enabled()) return;
        // Establish the shared connection off the startup/request path. Never prefill user data.
        io.submit(() -> redis.hasKey(key(Section.BANNERS)));
    }

    private <T> Supplier<T> readOnly(Supplier<T> load) {
        return () -> reads.execute(status -> load.get());
    }

    @Override
    public List<CategoryResponse> categories(Supplier<List<CategoryResponse>> load) {
        return cached(Section.CATEGORIES, settings.categoryTtl(), CATEGORIES, readOnly(load));
    }

    @Override
    public List<PublicBannerResponse> banners(Supplier<List<PublicBannerResponse>> load) {
        return cached(Section.BANNERS, settings.bannerTtl(), BANNERS, readOnly(load));
    }

    @Override
    public EventSearchResponse events(EventSearchRequest r, Supplier<EventSearchResponse> load) {
        if (!Boolean.TRUE.equals(r.upcoming())
                || !Boolean.TRUE.equals(r.bookable())
                || !Integer.valueOf(0).equals(r.page())
                || !Integer.valueOf(4).equals(r.size())
                || r.q() != null
                || r.city() != null
                || r.category() != null
                || r.ticketType() != null
                || r.from() != null
                || r.to() != null
                || Boolean.FALSE.equals(r.featured())) {
            return readOnly(load).get();
        }
        return cached(
                r.featured() == null ? Section.UPCOMING : Section.FEATURED,
                settings.eventTtl(),
                EVENTS,
                readOnly(load));
    }

    private String key(Section section) {
        return settings.prefix() + ":" + section.name().toLowerCase(Locale.ROOT);
    }

    private <T> T cached(Section section, Duration ttl, TypeReference<T> type, Supplier<T> load) {
        if (!settings.enabled()
                || ttl.toMillis() <= 0
                || System.currentTimeMillis() < retryAt.get()
                || (TransactionSynchronizationManager.isActualTransactionActive()
                        && !TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            return load.get();
        }
        String key = key(section);
        // A failed eviction must be retried before this instance trusts the key again.
        Object pending = pendingDeletes.get(section);
        if (pending != null) {
            if (call(() -> redis.delete(key), null) == null) return load.get();
            pendingDeletes.remove(section, pending);
        }
        String token = LOADING + UUID.randomUUID();
        String value =
                call(
                        () -> {
                            var ops = redis.opsForValue();
                            String hit = ops.get(key);
                            if (hit == null
                                    && Boolean.TRUE.equals(
                                            ops.setIfAbsent(key, token, Duration.ofSeconds(3)))) {
                                return token;
                            }
                            // Give another request a short head start on a cold key, without
                            // holding a DB connection.
                            for (int delay = 4;
                                    (hit == null || hit.startsWith(LOADING)) && delay <= 32;
                                    delay *= 2) {
                                Thread.sleep(delay);
                                hit = ops.get(key);
                            }
                            return hit;
                        },
                        null);
        if (value == null) return load.get();
        if (!value.equals(token)) {
            if (value.startsWith(LOADING)) return load.get();
            try {
                T decoded = json.readValue(value, type);
                if (valid(section, decoded)) return decoded;
            } catch (RuntimeException invalid) {
                log.warn("Invalid homepage cache entry for {}", section);
            }
        }
        // Keep DB work on the request thread; never retry or mask an application error.
        T result = load.get();
        if (result != null) {
            long lifetime = lifetimeMillis(result, ttl);
            call(
                    () ->
                            redis.execute(
                                    PUBLISH,
                                    List.of(key),
                                    value,
                                    Long.toString(lifetime),
                                    json.writeValueAsString(result)),
                    0L);
        }
        return result;
    }

    // A show that starts soon must not remain in an upcoming list for the full TTL.
    private long lifetimeMillis(Object result, Duration ttl) {
        long limit = ttl.toMillis();
        if (result instanceof EventSearchResponse page && !page.items().isEmpty()) {
            Instant first = page.items().getFirst().startsAt();
            if (first != null)
                limit = Math.min(limit, Duration.between(Instant.now(), first).toMillis());
        }
        return Math.max(
                1, limit - ThreadLocalRandom.current().nextLong(1 + Math.max(0, limit / 20)));
    }

    private boolean valid(Section section, Object decoded) {
        if (section == Section.CATEGORIES) {
            return decoded instanceof List<?> categories
                    && categories.stream()
                            .allMatch(
                                    item ->
                                            item instanceof CategoryResponse category
                                                    && category.categoryId() != null
                                                    && category.name() != null
                                                    && !category.name().isBlank()
                                                    && category.slug() != null
                                                    && !category.slug().isBlank());
        }
        if (decoded instanceof EventSearchResponse page) {
            return page.page() == 0
                    && page.size() == 4
                    && page.items() != null
                    && page.items().size() <= 4
                    && page.total() >= page.items().size()
                    && page.items().stream()
                            .allMatch(
                                    item ->
                                            item != null
                                                    && item.id() != null
                                                    && item.startsAt() != null
                                                    && item.slug() != null
                                                    && item.title() != null);
        }
        return decoded instanceof List<?> banners
                && banners.stream()
                        .allMatch(
                                item ->
                                        item instanceof PublicBannerResponse b
                                                && b.id() != null
                                                && b.title() != null
                                                && b.imageUrl() != null
                                                && b.targetUrl() != null);
    }

    @Override
    public void invalidateAfterCommit(Section... sections) {
        if (!settings.enabled() || sections.length == 0) return;
        List<String> keys = Arrays.stream(sections).map(this::key).toList();
        TransactionLog.afterCommit(
                () -> {
                    if (call(() -> redis.delete(keys), null) == null) {
                        for (Section section : sections) pendingDeletes.put(section, new Object());
                    }
                });
    }

    private <T> T call(Callable<T> operation, T fallback) {
        Future<T> future = null;
        try {
            future = io.submit(operation);
            return future.get(settings.timeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RejectedExecutionException busy) {
            return fallback;
        } catch (ExecutionException | TimeoutException ex) {
            long now = System.currentTimeMillis();
            if (retryAt.getAndSet(now + 5000) <= now) {
                log.warn(
                        "Homepage cache unavailable ({}), using database",
                        ex.getClass().getSimpleName());
            }
        } finally {
            if (future != null && !future.isDone()) future.cancel(true);
        }
        return fallback;
    }

    @PreDestroy
    void close() {
        io.shutdownNow();
    }
}
