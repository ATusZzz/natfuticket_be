package nhom03.natfuticket.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import static org.junit.jupiter.api.Assertions.*;

class RequestLoggingFilterTests {
    private final Logger logger = (Logger) LoggerFactory.getLogger(RequestLoggingFilter.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>() {
        @Override
        protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing();
            super.append(event);
        }
    };

    @BeforeEach
    void captureLogs() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void stopCapturingLogs() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void logsRouteTemplateAndServerRequestIdWithoutRequestData() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/bookings/private-booking-code");
        request.setQueryString("token=private-token");
        request.addHeader("X-Request-Id", "caller-controlled-id");
        var response = new MockHttpServletResponse();

        new RequestLoggingFilter(0).doFilter(request, response, (req, res) -> {
            req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/bookings/{code}");
            assertEquals(response.getHeader("X-Request-Id"), MDC.get(RequestLoggingFilter.REQUEST_ID));
        });

        String requestId = response.getHeader("X-Request-Id");
        assertEquals(requestId, UUID.fromString(requestId).toString());
        assertNull(MDC.get(RequestLoggingFilter.REQUEST_ID));
        assertEquals(1, appender.list.size());
        var event = appender.list.getFirst();
        assertEquals(requestId, event.getMDCPropertyMap().get(RequestLoggingFilter.REQUEST_ID));
        assertTrue(event.getFormattedMessage().contains("route=/api/bookings/{code}"));
        assertTrue(event.getFormattedMessage().contains("status=200 durationMs="));
        assertFalse(event.getFormattedMessage().contains("private-"));
        assertFalse(event.getFormattedMessage().contains("caller-controlled-id"));
    }

    @Test
    void skipsFastSuccessAndLogsUnhandledErrorsWithoutExceptionMessages() throws Exception {
        var filter = new RequestLoggingFilter(Long.MAX_VALUE);
        filter.doFilter(new MockHttpServletRequest("GET", "/api/events"), new MockHttpServletResponse(),
                (request, response) -> {});
        assertTrue(appender.list.isEmpty());

        var failure = new IllegalStateException("private-exception-message");
        var request = new MockHttpServletRequest("POST", "/api/bookings");
        var response = new MockHttpServletResponse();
        var thrown = assertThrows(IllegalStateException.class, () ->
                filter.doFilter(request, response, (req, res) -> { throw failure; }));

        assertSame(failure, thrown);
        assertNull(MDC.get(RequestLoggingFilter.REQUEST_ID));
        var event = appender.list.getFirst();
        assertEquals(Level.ERROR, event.getLevel());
        assertTrue(event.getFormattedMessage().contains("errorType=IllegalStateException"));
        assertFalse(event.getFormattedMessage().contains("private-exception-message"));
        assertNull(event.getThrowableProxy());
    }
}
