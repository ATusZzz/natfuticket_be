package nhom03.natfuticket.service.impl;

import java.util.Optional;
import nhom03.natfuticket.dto.request.AdminUserRoleRequest;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.AdminUserRepository;
import nhom03.natfuticket.repository.RefreshTokenRepository;
import nhom03.natfuticket.service.AdminAuditService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminStaffRoleTests {
    @ParameterizedTest
    @CsvSource({"CUSTOMER,STAFF", "STAFF,ORGANIZER"})
    void changingRolesCannotBypassAnEventAssignment(RoleEnum before, RoleEnum after) {
        var repository = mock(AdminUserRepository.class);
        var tokens = mock(RefreshTokenRepository.class);
        var audit = mock(AdminAuditService.class);
        var target = new Account();
        target.setRole(before);
        when(repository.findActiveAdministratorId(1L)).thenReturn(Optional.of(1L));
        when(repository.findForUpdate(2L)).thenReturn(Optional.of(target));
        var service = new AdminUserServiceImpl(repository, tokens, audit);
        var ex = assertThrows(ResponseStatusException.class, () ->
                service.changeRole(2L, new AdminUserRoleRequest(after, "Kiểm thử"), 1L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(before, target.getRole());
        verifyNoInteractions(tokens, audit);
    }
}
