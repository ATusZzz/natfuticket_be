package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminBannerRequest;
import nhom03.natfuticket.entity.Banner;
import nhom03.natfuticket.repository.BannerRepository;
import nhom03.natfuticket.repository.HeroBannerRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

class BannerServiceImplTest {
    private final BannerRepository repository = mock(BannerRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final BannerServiceImpl service = new BannerServiceImpl(repository, audit);

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://example.org/a",
                "/api/banners/images/test.png",
                "https://",
                "https://user@example.org/banner"
            })
    void rejectsInvalidImageLinks(String url) {
        var request =
                new AdminBannerRequest(
                        null, "Festival", url, "/event", true, 0, null, null, "review");
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.create(request, 1L))
                        .getStatusCode());
        verifyNoInteractions(repository, audit);
    }

    @Test
    void rejectsEmptySchedule() {
        var now = Instant.parse("2025-01-01T00:00:00Z");
        var request =
                new AdminBannerRequest(
                        null,
                        "Festival",
                        "https://example.org/a",
                        "/event",
                        true,
                        0,
                        now,
                        now,
                        "review");
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.create(request, 1L))
                        .getStatusCode());
        verifyNoInteractions(repository, audit);
    }

    @Test
    void manualDeleteCannotRemoveHeroSlide() {
        var b = new Banner();
        b.setTargetUrl(HeroBannerRepository.LINK_PREFIX + "7&slug=show");
        b.setVersion(1L);
        when(repository.findForUpdate(1L)).thenReturn(Optional.of(b));
        assertEquals(
                HttpStatus.CONFLICT,
                assertThrows(
                                ResponseStatusException.class,
                                () -> service.delete(1L, 1L, "review", 1L))
                        .getStatusCode());
        verify(repository, never()).delete(any());
        verifyNoInteractions(audit);
    }
}
