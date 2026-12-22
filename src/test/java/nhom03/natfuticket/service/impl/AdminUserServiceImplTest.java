package nhom03.natfuticket.service.impl;

import static nhom03.natfuticket.enums.RoleEnum.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminUserRoleRequest;
import nhom03.natfuticket.dto.request.AdminUserStatusRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AdminUserRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

class AdminUserServiceImplTest {
    private final AdminUserRepository users = mock(AdminUserRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final AdminUserServiceImpl service = new AdminUserServiceImpl(users, tokens, audit);

    private Account target(RoleEnum role, boolean active) {
        when(users.findActiveAdministratorId(1L)).thenReturn(Optional.of(1L));
        Account a = new Account();
        a.setAccountId(2L);
        a.setRole(role);
        a.setIsActive(active);
        a.setIsEmailVerified(true);
        a.setSessionVersion(7L);
        when(users.findForUpdate(2L)).thenReturn(Optional.of(a));
        return a;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void statusChangeInvalidatesSessionsOnce(boolean active) {
        Account a = target(CUSTOMER, !active);
        var req = new AdminUserStatusRequest(active, "review");
        service.changeStatus(2L, req, 1L);
        service.changeStatus(2L, req, 1L);
        assertEquals(active, a.getIsActive());
        assertEquals(8L, a.getSessionVersion());
        verify(tokens).deleteAllByAccountId(2L);
        verify(users).saveAndFlush(a);
        verify(audit)
                .record(
                        1L,
                        "ACCOUNT",
                        2L,
                        "CHANGE_STATUS",
                        "review",
                        String.valueOf(!active),
                        String.valueOf(active));
    }

    @ParameterizedTest
    @EnumSource(
            value = RoleEnum.class,
            names = {"ADMIN", "STAFF", "ORGANIZER"})
    void roleChangeRetainsOneAuditOnRetry(RoleEnum role) {
        Account a = target(CUSTOMER, true);
        var req = new AdminUserRoleRequest(role, "review");
        service.changeRole(2L, req, 1L);
        service.changeRole(2L, req, 1L);
        assertEquals(role, a.getRole());
        assertEquals(8L, a.getSessionVersion());
        verify(tokens).deleteAllByAccountId(2L);
        verify(audit).record(1L, "ACCOUNT", 2L, "CHANGE_ROLE", "review", "CUSTOMER", role.name());
    }

    @Test
    void revokedActorCannotModifyAnotherAccount() {
        var e =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.changeStatus(
                                        2L, new AdminUserStatusRequest(false, "review"), 1L));
        assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode());
        verify(users, never()).findForUpdate(anyLong());
        verifyNoInteractions(tokens, audit);
    }

    @Test
    void cannotPromoteUnverifiedAccount() {
        Account a = target(CUSTOMER, true);
        a.setIsEmailVerified(false);
        var e =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.changeRole(
                                        2L, new AdminUserRoleRequest(ADMIN, "review"), 1L));
        assertEquals(HttpStatus.CONFLICT, e.getStatusCode());
        assertEquals(CUSTOMER, a.getRole());
        verifyNoInteractions(tokens, audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lastAdministratorCannotLoseAccess(boolean lock) {
        Account a = target(ADMIN, true);
        when(users.countByRoleAndIsActiveTrueAndIsEmailVerifiedTrue(ADMIN)).thenReturn(1L);
        var e =
                assertThrows(
                        ResponseStatusException.class,
                        () -> {
                            if (lock)
                                service.changeStatus(
                                        2L, new AdminUserStatusRequest(false, "review"), 1L);
                            else
                                service.changeRole(
                                        2L, new AdminUserRoleRequest(STAFF, "review"), 1L);
                        });
        assertEquals(HttpStatus.CONFLICT, e.getStatusCode());
        assertTrue(a.getIsActive());
        assertEquals(ADMIN, a.getRole());
        verifyNoInteractions(tokens, audit);
    }

    @Test
    void missingAccountReturnsNotFound() {
        assertEquals(
                HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.get(99L))
                        .getStatusCode());
    }
}
