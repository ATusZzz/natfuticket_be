package nhom03.natfuticket.service.impl;

import static org.mockito.Mockito.*;

import nhom03.natfuticket.repository.AdminAuditLogRepository;

import org.junit.jupiter.api.Test;

class AdminAuditServiceImplTest {
    @Test
    void stripsReasonButPreservesActorAndValues() {
        var repository = mock(AdminAuditLogRepository.class);
        new AdminAuditServiceImpl(repository)
                .record(
                        1L,
                        "EVENT",
                        7L,
                        "REVIEW_EVENT",
                        "  approved  ",
                        "PENDING_REVIEW",
                        "PUBLISHED");
        verify(repository)
                .save(
                        argThat(
                                log ->
                                        log.getActorAccountId().equals(1L)
                                                && log.getTargetId().equals(7L)
                                                && log.getReason().equals("approved")
                                                && log.getTargetType().equals("EVENT")
                                                && log.getAction().equals("REVIEW_EVENT")
                                                && log.getBeforeValue().equals("PENDING_REVIEW")
                                                && log.getAfterValue().equals("PUBLISHED")));
    }
}
