package nhom03.natfuticket.entity;
import jakarta.persistence.*; import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity @Table(name="staff_assignments",uniqueConstraints=@UniqueConstraint(name="uq_staff_assignments_account",columnNames="account_id"))
public class StaffAssignment { @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long assignmentId; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="event_id",nullable=false) private Event event; @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="account_id",nullable=false) private Account account; }
