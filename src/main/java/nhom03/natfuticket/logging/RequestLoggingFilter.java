package nhom03.natfuticket.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {
    public static final String REQUEST_ID = "requestId";
    private final long slowRequestMs;

    public RequestLoggingFilter(@Value("${app.logging.slow-request-ms:3000}") long slowRequestMs) {
        this.slowRequestMs = slowRequestMs;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/")
                && !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = UUID.randomUUID().toString();
        String previous = MDC.get(REQUEST_ID);
        response.setHeader("X-Request-Id", requestId);
        MDC.put(REQUEST_ID, requestId);
        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
            long duration = elapsedMs(started);
            if (response.getStatus() >= 500) {
                log.error("API gặp lỗi method={} route={} status={} durationMs={}",
                        method(request), route(request), response.getStatus(), duration);
            } else if (duration >= slowRequestMs) {
                log.info("API phản hồi chậm method={} route={} status={} durationMs={}",
                        method(request), route(request), response.getStatus(), duration);
            }
        } catch (ServletException | IOException | RuntimeException ex) {
            Throwable cause = ex.getCause() == null ? ex : ex.getCause();
            log.error("API gặp ngoại lệ method={} route={} durationMs={} errorType={}",
                    method(request), route(request), elapsedMs(started), cause.getClass().getSimpleName());
            throw ex;
        } finally {
            if (previous == null) MDC.remove(REQUEST_ID);
            else MDC.put(REQUEST_ID, previous);
        }
    }

    public static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? "unmapped" : pattern.toString();
    }

    public static String method(HttpServletRequest request) {
        String method = request.getMethod();
        return switch (method) {
            case "GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "CONNECT" -> method;
            default -> "OTHER";
        };
    }

    private static long elapsedMs(long started) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }
}
