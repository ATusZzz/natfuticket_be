package nhom03.natfuticket.controller;

import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.EventDetailService;
import nhom03.natfuticket.service.EventSearchService;
import nhom03.natfuticket.service.EventService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringJUnitConfig(EventWriteAuthorizationTests.Config.class)
class EventWriteAuthorizationTests {
    @Autowired private EventController controller;
    @Autowired private EventService events;
    private final CreateEventRequest draft = mock(CreateEventRequest.class);

    @BeforeEach
    void resetInteractions() {
        clearInvocations(events);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(value = RoleEnum.class, names = {"CUSTOMER", "ORGANIZER"})
    void eventAuthorsCanCreateAndUpdateDrafts(RoleEnum role) {
        // Kiểm tra: CUSTOMER và ORGANIZER được tạo sự kiện và cập nhật bản nháp.
        var authentication = authenticate(role);
        assertEquals(HttpStatus.CREATED, controller.create(draft, authentication).getStatusCode());
        assertEquals(HttpStatus.OK, controller.update(8L, draft, authentication).getStatusCode());
        verify(events).createEvent(draft, 4L);
        verify(events).updateEvent(8L, draft, 4L);
    }

    @ParameterizedTest
    @EnumSource(value = RoleEnum.class, names = {"ADMIN", "STAFF"})
    void otherRolesAreDeniedBeforeEventWrites(RoleEnum role) {
        // Kiểm tra: ADMIN và STAFF bị từ chối trước khi ghi sự kiện.
        var authentication = authenticate(role);
        assertThrows(AccessDeniedException.class, () -> controller.create(draft, authentication));
        assertThrows(AccessDeniedException.class, () -> controller.update(8L, draft, authentication));
        verifyNoInteractions(events);
    }

    private UsernamePasswordAuthenticationToken authenticate(RoleEnum role) {
        var user = new User();
        user.setUserId(4L);
        var account = new Account();
        account.setRole(role);
        account.setUser(user);
        var principal = new CustomerUserDetails(account);
        var authentication = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return authentication;
    }

    @Configuration
    @EnableMethodSecurity
    static class Config {
        @Bean
        EventService events() {
            return mock(EventService.class);
        }

        @Bean
        EventController eventController(EventService events) {
            return new EventController(mock(EventSearchService.class), mock(EventDetailService.class), events);
        }
    }
}
