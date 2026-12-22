package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminSettingsRequest;
import nhom03.natfuticket.entity.SystemSettings;
import nhom03.natfuticket.repository.SystemSettingsRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

class SystemSettingsServiceImplTest {
    private final SystemSettingsRepository repository = mock(SystemSettingsRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final SystemSettingsServiceImpl service =
            new SystemSettingsServiceImpl(repository, audit);

    private AdminSettingsRequest request(long version) {
        return new AdminSettingsRequest(
                version,
                15,
                5,
                new BigDecimal("5.50"),
                true,
                24,
                " NATFU ",
                " help@example.org ",
                " 0123456789 ",
                true,
                "review");
    }

    @Test
    void missingConfigurationIsUnavailable() {
        assertEquals(
                HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ResponseStatusException.class, service::get).getStatusCode());
    }

    @Test
    void staleSettingsCannotOverwriteNewValues() {
        var settings = new SystemSettings();
        settings.setVersion(2L);
        settings.setPlatformName("current");
        when(repository.findForUpdate()).thenReturn(Optional.of(settings));
        assertEquals(
                HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, () -> service.update(request(1L), 1L))
                        .getStatusCode());
        assertEquals("current", settings.getPlatformName());
        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @Test
    void normalizesContactFieldsBeforePublishing() {
        var settings = new SystemSettings();
        settings.setVersion(2L);
        settings.setTicketHoldMinutes(10);
        settings.setMaxTicketsPerOrder(4);
        settings.setPlatformFeePercent(BigDecimal.ONE);
        settings.setEnableRefunds(false);
        settings.setRefundDeadlineHours(0);
        settings.setMaintenanceMode(false);
        when(repository.findForUpdate()).thenReturn(Optional.of(settings));
        when(repository.findById(1L)).thenReturn(Optional.of(settings));
        service.update(request(2L), 1L);
        var config = service.publicConfig();
        assertEquals("NATFU", config.platformName());
        assertEquals("help@example.org", config.supportEmail());
        assertEquals("0123456789", config.supportPhone());
        assertTrue(config.maintenanceMode());
        verify(repository).saveAndFlush(settings);
    }
}
