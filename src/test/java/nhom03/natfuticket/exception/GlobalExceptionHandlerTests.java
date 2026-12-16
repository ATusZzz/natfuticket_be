package nhom03.natfuticket.exception;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.jsonwebtoken.JwtException;
import nhom03.natfuticket.dto.response.ErrorResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailSendException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTests {

    private MockMvc mvc;
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new TestEndpoints())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void usernameNotFoundReturns401WithSharedResponseAndWarning() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/account"))
                .andExpect(status().isUnauthorized()).andReturn();

        assertResponse(result, 401, "Unauthorized", "Không tìm thấy tài khoản",
                "/test/errors/account");
    }

    @Test
    void jwtFailureReturns401WithoutLeakingExceptionDetails() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/token"))
                .andExpect(status().isUnauthorized()).andReturn();

        assertResponse(result, 401, "Unauthorized", "Đã xảy ra lỗi",
                "/test/errors/token");

        assertFalse(result.getResponse().getContentAsString().contains("private-token-marker"));
        assertFalse(appender.list.getFirst().getFormattedMessage().contains("private-token-marker"));
    }

    @Test
    void invalidArgumentReturns400WithSharedResponseAndWarning() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/argument"))
                .andExpect(status().isBadRequest()).andReturn();

        assertResponse(result, 400, "Bad Request", "Thông tin không hợp lệ",
                "/test/errors/argument");
    }

    private void assertResponse(MvcResult result, int status, String reason,
                                String message, String path) throws Exception {
        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        ErrorResponse response = JsonMapper.builder().build().readValue(json, ErrorResponse.class);

        assertNotNull(response.timestamp());
        assertEquals(status, response.status());
        assertEquals(reason, response.error());
        assertEquals(message, response.message());
        assertEquals(path, response.path());
        assertNull(response.validationErrors());
        assertEquals(1, appender.list.size());
        assertEquals(Level.WARN, appender.list.getFirst().getLevel());
        assertTrue(appender.list.getFirst().getFormattedMessage().contains(path));
    }

    @Test
    void mailFailureReturns503WithoutExposingSmtpDetails() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/mail"))
                .andExpect(status().isServiceUnavailable()).andReturn();

        assertResponse(result, 503, "Service Unavailable", "Chưa thể gửi email OTP.",
                "/test/errors/mail");
        assertFalse(result.getResponse().getContentAsString().contains("private-smtp-details"));
        assertFalse(appender.list.getFirst().getFormattedMessage().contains("private-smtp-details"));
        assertNull(appender.list.getFirst().getThrowableProxy());
    }

    @Test
    void unexpectedFailureKeepsDetailsInServerLogs() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/unexpected"))
                .andExpect(status().isInternalServerError()).andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals("Đã xảy ra lỗi", JsonMapper.builder().build().readValue(body, ErrorResponse.class).message());
        assertFalse(body.contains("private-database-marker"));
        assertEquals(Level.ERROR, appender.list.getFirst().getLevel());
    }

    @Test
    void upstreamTechnicalFailureReturnsGenericMessage() throws Exception {
        MvcResult result = mvc.perform(get("/test/errors/upstream"))
                .andExpect(status().isBadGateway()).andReturn();
        assertResponse(result, 502, "Bad Gateway", "Đã xảy ra lỗi", "/test/errors/upstream");
    }

    @TestComponent
    @RestController
    static class TestEndpoints {

        @GetMapping("/test/errors/mail")
        void mailFailure() {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa thể gửi email OTP.", new MailSendException("private-smtp-details"));
        }

        @GetMapping("/test/errors/unexpected")
        void unexpected() {
            throw new IllegalStateException("private-database-marker");
        }

        @GetMapping("/test/errors/upstream")
        void upstream() {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "private-upstream-marker");
        }

        @GetMapping("/test/errors/account")
        void missingAccount() {
            throw new UsernameNotFoundException("Không tìm thấy tài khoản");
        }

        @GetMapping("/test/errors/token")
        void invalidToken() {
            throw new JwtException("private-token-marker");
        }

        @GetMapping("/test/errors/argument")
        void invalidArgument() {
            throw new IllegalArgumentException("Thông tin không hợp lệ");
        }
    }
}
