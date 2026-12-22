package nhom03.natfuticket.controller;

import java.time.Instant;
import java.util.List;
import nhom03.natfuticket.dto.response.CreateEventResponse;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.exception.GlobalExceptionHandler;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.security.CustomerUserDetailsService;
import nhom03.natfuticket.security.JwtService;
import nhom03.natfuticket.security.SecurityConfig;
import nhom03.natfuticket.service.*;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real Spring Security filters and method authorization, with services isolated from DB. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OrganizerSecurityApiTests {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private EventService events;
    private OrganizerPaymentInfoService paymentInfos;
    private CheckInService checkIn;

    @BeforeAll
    void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "app.jwt.secret.access=test-only-access-key-not-for-real-app-123456789-extra",
                "app.jwt.secret.refresh=test-only-refresh-key-not-for-real-app-987654321-extra",
                "app.jwt.access-token-expiration-ms=900000", "app.jwt.refresh-token-expiration-ms=604800000",
                "app.cors.allowed-origins=http://localhost:5173");
        context.register(TestConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        events = context.getBean(EventService.class);
        paymentInfos = context.getBean(OrganizerPaymentInfoService.class);
        checkIn = context.getBean(CheckInService.class);
    }

    @BeforeEach void resetMocks() { reset(events, paymentInfos, checkIn); }
    @AfterAll void close() { context.close(); }

    @Test
    void organizerListRequiresOrganizerRoleAndForwardsOwnerAndFilter() throws Exception {
        mvc.perform(get("/api/organizer/events")).andExpect(status().isUnauthorized());
        for (RoleEnum role : List.of(RoleEnum.CUSTOMER, RoleEnum.STAFF, RoleEnum.ADMIN)) {
            mvc.perform(get("/api/organizer/events").with(actor(role))).andExpect(status().isForbidden());
        }
        when(events.getOrganizerEvents(17L, EventStatusEnum.PUBLISHED)).thenReturn(List.of());
        mvc.perform(get("/api/organizer/events").param("status", " published ").with(actor(RoleEnum.ORGANIZER)))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        verify(events).getOrganizerEvents(17L, EventStatusEnum.PUBLISHED);
    }

    @Test
    void protectedEventReportsDenyOtherRolesAndGuest() throws Exception {
        for (String path : List.of("ticket-quantity", "ticket-sales-status", "revenue", "statistics", "bookings", "staff", "check-in-progress")) {
            mvc.perform(get("/api/organizer/events/11/" + path)).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/organizer/events/11/" + path).with(actor(RoleEnum.CUSTOMER))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(events);
    }

    @Test
    void cancellationRequiresCsrfAndValidReasonBeforeCallingService() throws Exception {
        String path = "/api/organizer/events/11/cancel";
        mvc.perform(post(path).with(actor(RoleEnum.ORGANIZER)).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Storm\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).with(actor(RoleEnum.ORGANIZER)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).with(actor(RoleEnum.CUSTOMER)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Storm\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(events);
    }

    @Test
    void checkInOnlyAllowsOrganizerAndStaffAndRequiresTicketReference() throws Exception {
        String path = "/api/check-in";
        String body = "{\"eventId\":11,\"ticketCode\":\"TICKET-1\"}";
        for (RoleEnum role : List.of(RoleEnum.CUSTOMER, RoleEnum.ADMIN)) {
            mvc.perform(post(path).with(actor(role)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(path).with(actor(RoleEnum.ORGANIZER)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"eventId\":11}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).with(actor(RoleEnum.STAFF)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        verify(checkIn).checkIn(argThat(r -> r.eventId().equals(11L) && "TICKET-1".equals(r.ticketCode())), eq(7L));
    }

    @Test
    void creationAllowsCustomerAndOrganizerButRejectsStaffAndInvalidZones() throws Exception {
        String valid = """
                {"title":"Sự kiện","categoryId":1,"status":"DRAFT","bannerUrl":"https://example.test/banner.png",
                 "venue":{"name":"Nhà hát","address":"Địa chỉ","city":"Hà Nội","capacity":100},"shows":[]}
                """;
        when(events.createEvent(any(), eq(17L))).thenReturn(new CreateEventResponse(11L, "su-kien", "DRAFT", "Đã lưu"));
        for (RoleEnum role : List.of(RoleEnum.CUSTOMER, RoleEnum.ORGANIZER)) {
            mvc.perform(post("/api/events").with(actor(role)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(valid))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"));
        }
        mvc.perform(post("/api/events").with(actor(RoleEnum.STAFF)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isForbidden());
        String invalidZone = """
                {"title":"Sự kiện","categoryId":1,"status":"DRAFT","seatingMapUrl":"map",
                 "venue":{"name":"Nhà hát","address":"Địa chỉ","city":"Hà Nội","capacity":100},
                 "shows":[{"showName":"Suất 1","startTime":"2027-02-01T00:00:00Z","endTime":"2027-02-01T02:00:00Z",
                   "ticketTypes":[{"name":"VIP","price":100,"totalQuantity":10,"maxPerOrder":2,
                     "saleStartAt":"2027-01-01T00:00:00Z","saleEndAt":"2027-01-02T00:00:00Z","colorCode":"#123456",
                     "zones":[{"points":[{"x":-1,"y":0},{"x":50,"y":0},{"x":50,"y":20}]}]}]}]}
                """;
        mvc.perform(post("/api/events").with(actor(RoleEnum.CUSTOMER)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(invalidZone))
                .andExpect(status().isBadRequest());
        verify(events, times(2)).createEvent(argThat(request -> "https://example.test/banner.png".equals(request.bannerUrl())), eq(17L));
    }

    @Test
    void paymentInfoEndpointsEnforceOrganizerRoleCsrfValidationAndNoStoreHeader() throws Exception {
        String path = "/api/organizer/events/21/payment-info";
        String validBody = """
                {"bankName":"Vietcombank","accountHolderName":"NGUYỄN VĂN A","accountNumber":"001234567890"}
                """;

        // Guest -> 401
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(put(path).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isUnauthorized());

        // Non-ORGANIZER roles (CUSTOMER, STAFF, ADMIN) -> 403
        for (RoleEnum role : List.of(RoleEnum.CUSTOMER, RoleEnum.STAFF, RoleEnum.ADMIN)) {
            mvc.perform(get(path).with(actor(role))).andExpect(status().isForbidden());
            mvc.perform(put(path).with(actor(role)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(validBody))
                    .andExpect(status().isForbidden());
        }

        // ORGANIZER PUT without CSRF -> 403
        mvc.perform(put(path).with(actor(RoleEnum.ORGANIZER)).contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isForbidden());

        // Validation failures -> 400 (non-digits, hyphens, letters, blank)
        for (String invalidBody : List.of(
                validBody.replace("\"001234567890\"", "1234567890"),
                "{\"bankName\":\"Vietcombank\",\"accountHolderName\":\"NGUYEN VAN A\",\"accountNumber\":\"123ABC456\"}",
                "{\"bankName\":\"Vietcombank\",\"accountHolderName\":\"NGUYEN VAN A\",\"accountNumber\":\"123-456-789\"}",
                "{\"bankName\":\"   \",\"accountHolderName\":\"NGUYEN VAN A\",\"accountNumber\":\"00123456\"}",
                "{\"bankName\":\"Vietcombank\",\"accountHolderName\":\"   \",\"accountNumber\":\"00123456\"}")) {
            mvc.perform(put(path).with(actor(RoleEnum.ORGANIZER)).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(invalidBody))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(paymentInfos);

        // ORGANIZER GET & PUT succeed with Cache-Control: no-store
        var response = new OrganizerPaymentInfoResponse(
                21L, "COMPLETED", Instant.parse("2026-12-20T15:00:00Z"),
                Instant.parse("2026-12-22T15:00:00Z"),
                new OrganizerPaymentInfoResponse.PaymentInfoData(
                        "Vietcombank", "NGUYỄN VĂN A", "001234567890", Instant.parse("2026-12-21T10:00:00Z")),
                null, true);
        when(paymentInfos.getPaymentInfo(21L, 17L)).thenReturn(response);
        when(paymentInfos.upsertPaymentInfo(eq(21L), any(), eq(17L))).thenReturn(response);

        mvc.perform(get(path).with(actor(RoleEnum.ORGANIZER)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.paymentInfo.accountNumber").value("001234567890"))
                .andExpect(jsonPath("$.editable").value(true));

        mvc.perform(put(path).with(actor(RoleEnum.ORGANIZER)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.paymentInfo.accountNumber").value("001234567890"));
    }

    private static RequestPostProcessor actor(RoleEnum role) {
        Account account = new Account(); account.setAccountId(7L); account.setRole(role); account.setEmail("test@example.invalid");
        User user = new User(); user.setUserId(17L); user.setAccount(account); account.setUser(user);
        return user(new CustomerUserDetails(account));
    }

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CustomerUserDetailsService.class,
            OrganizerEventController.class, CheckInController.class, EventController.class, GlobalExceptionHandler.class})
    static class TestConfig {
        @Bean AccountRepository accounts() { return mock(AccountRepository.class); }
        @Bean EventService events() { return mock(EventService.class); }
        @Bean OrganizerPaymentInfoService paymentInfos() { return mock(OrganizerPaymentInfoService.class); }
        @Bean CheckInService checkIn() { return mock(CheckInService.class); }
        @Bean EventSearchService search() { return mock(EventSearchService.class); }
        @Bean EventDetailService details() { return mock(EventDetailService.class); }
        @Bean ObjectMapper mapper() { return JsonMapper.builder().build(); }
    }
}
