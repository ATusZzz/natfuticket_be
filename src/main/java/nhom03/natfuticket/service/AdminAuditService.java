package nhom03.natfuticket.service;

public interface AdminAuditService {
    void record(
            Long actorId,
            String targetType,
            Long targetId,
            String action,
            String reason,
            String before,
            String after);
}
