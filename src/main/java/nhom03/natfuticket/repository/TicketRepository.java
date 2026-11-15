package nhom03.natfuticket.repository;
import jakarta.persistence.LockModeType; import nhom03.natfuticket.entity.Ticket; import org.springframework.data.jpa.repository.*; import org.springframework.data.repository.query.Param; import java.util.Optional;
public interface TicketRepository extends JpaRepository<Ticket,Long> { @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("SELECT t FROM Ticket t JOIN FETCH t.show s JOIN FETCH s.event JOIN FETCH t.ticketType WHERE t.ticketCode=:code") Optional<Ticket> findForCheckIn(@Param("code") String code); }
