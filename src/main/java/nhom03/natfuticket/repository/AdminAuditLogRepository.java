package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.AdminAuditLog;

import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {
    interface Actor {
        Long getActorId();
        String getActorName();
    }

    @Query("""
            select u.account.accountId as actorId, u.fullName as actorName
            from User u where u.account.accountId in :ids
            """)
    List<Actor> findActors(@Param("ids") List<Long> ids);

    List<AdminAuditLog> findTop50ByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
            String targetType, Long targetId);
}
