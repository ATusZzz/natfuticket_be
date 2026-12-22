package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminEventReviewRequest;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.repository.AdminAuditLogRepository;
import nhom03.natfuticket.repository.AdminEventRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

class AdminEventServiceImplTest {
    private final AdminEventRepository events = mock(AdminEventRepository.class);
    private final AdminAuditService audit = mock(AdminAuditService.class);
    private final AdminEventServiceImpl service =
            new AdminEventServiceImpl(events, mock(AdminAuditLogRepository.class), audit);

    @ParameterizedTest
    @EnumSource(
            value = EventStatusEnum.class,
            names = {"PENDING_REVIEW"},
            mode = EnumSource.Mode.EXCLUDE)
    void onlyPendingEventsCanBeReviewed(EventStatusEnum status) {
        Event event = new Event();
        event.setStatus(status);
        when(events.findForUpdate(7L)).thenReturn(Optional.of(event));
        var e =
                assertThrows(
                        ResponseStatusException.class,
                        () ->
                                service.review(
                                        7L,
                                        new AdminEventReviewRequest("PUBLISHED", "checked"),
                                        1L));
        assertEquals(HttpStatus.CONFLICT, e.getStatusCode());
        assertEquals(status, event.getStatus());
        verify(events, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLISHED", "REJECTED"})
    void recordsDecisionAndReason(String decision) {
        Event event = mock(Event.class, RETURNS_DEEP_STUBS);
        when(event.getStatus()).thenReturn(EventStatusEnum.PENDING_REVIEW);
        when(events.findForUpdate(7L)).thenReturn(Optional.of(event));
        service.review(7L, new AdminEventReviewRequest(decision, "checked"), 1L);
        verify(event).setStatus(EventStatusEnum.valueOf(decision));
        verify(events).saveAndFlush(event);
        verify(audit)
                .record(1L, "EVENT", 7L, "REVIEW_EVENT", "checked", "PENDING_REVIEW", decision);
    }

    @Test
    void missingProfile() {
        assertEquals(
                HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, () -> service.get(99L))
                        .getStatusCode());
    }
}
