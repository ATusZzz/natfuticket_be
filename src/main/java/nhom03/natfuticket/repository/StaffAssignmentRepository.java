package nhom03.natfuticket.repository;

import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.StaffAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, Long> {
    @Query("SELECT a FROM StaffAssignment a JOIN FETCH a.account ac JOIN FETCH ac.user WHERE a.event.eventId=:eventId ORDER BY ac.user.fullName")
    List<StaffAssignment> findByEventId(@Param("eventId") Long eventId);

    Optional<StaffAssignment> findByEvent_EventIdAndAccount_AccountId(Long eventId, Long accountId);

    // Keep the list so ambiguous legacy assignments can be refused explicitly.
    @Query("select a.event from StaffAssignment a where a.account.accountId = :accountId")
    List<Event> findAssignedEvents(@Param("accountId") Long accountId);
}
