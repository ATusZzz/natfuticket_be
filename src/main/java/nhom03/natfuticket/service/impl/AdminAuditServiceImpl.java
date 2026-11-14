package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.entity.AdminAuditLog;
import nhom03.natfuticket.repository.AdminAuditLogRepository;
import nhom03.natfuticket.service.AdminAuditService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminAuditServiceImpl implements AdminAuditService {
    private final AdminAuditLogRepository repository;

    // Audit must commit/roll back with the operation it describes.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(
            Long actorId,
            String targetType,
            Long targetId,
            String action,
            String reason,
            String before,
            String after) {
        AdminAuditLog log = new AdminAuditLog();
        log.setActorAccountId(actorId);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setAction(action);
        log.setReason(reason.strip());
        log.setBeforeValue(before);
        log.setAfterValue(after);
        repository.save(log);
    }
}
