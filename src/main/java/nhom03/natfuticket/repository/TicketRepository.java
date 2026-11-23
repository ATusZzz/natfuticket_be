package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;

import nhom03.natfuticket.entity.Ticket;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "SELECT t FROM Ticket t JOIN FETCH t.show s JOIN FETCH s.event JOIN FETCH t.ticketType"
                    + " WHERE t.ticketCode=:code")
    Optional<Ticket> findForCheckIn(@Param("code") String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "SELECT t FROM Ticket t JOIN FETCH t.show s JOIN FETCH s.event JOIN FETCH t.ticketType"
                    + " WHERE t.ticketCode=:code AND t.qrTokenHash=:qrTokenHash")
    Optional<Ticket> findForCheckInByQrReference(
            @Param("code") String code, @Param("qrTokenHash") String qrTokenHash);

    String OWNED_FROM =
            " FROM Ticket t JOIN t.bookingDetail d JOIN d.booking b JOIN b.user u JOIN t.show s"
                    + " JOIN s.event e WHERE u.account.accountId=:accountId ";
    String EFFECTIVE_STATUS =
            " CASE WHEN t.status=nhom03.natfuticket.enums.TicketStatusEnum.USED THEN 'USED' WHEN"
                + " t.status=nhom03.natfuticket.enums.TicketStatusEnum.CANCELLED OR"
                + " e.status=nhom03.natfuticket.enums.EventStatusEnum.CANCELLED OR"
                + " s.status=nhom03.natfuticket.enums.ShowStatusEnum.CANCELLED THEN 'CANCELLED'"
                + " WHEN t.status=nhom03.natfuticket.enums.TicketStatusEnum.EXPIRED OR"
                + " s.endTime<=CURRENT_TIMESTAMP OR"
                + " s.status=nhom03.natfuticket.enums.ShowStatusEnum.COMPLETED THEN 'EXPIRED' ELSE"
                + " 'VALID' END ";
    String FILTER =
            " AND (:q='' OR lower(e.title) LIKE lower(concat('%',:q,'%')) OR lower(t.ticketCode)"
                    + " LIKE lower(concat('%',:q,'%'))) AND (:status='' OR :status='ALL' OR "
                    + EFFECTIVE_STATUS
                    + "=:status OR (:status='INACTIVE' AND "
                    + EFFECTIVE_STATUS
                    + " IN ('CANCELLED','EXPIRED')))";

    @EntityGraph(
            attributePaths = {"bookingDetail.booking", "ticketType", "show.event", "show.venue"})
    @Query("SELECT t " + OWNED_FROM + FILTER + " ORDER BY t.ticketId DESC")
    List<Ticket> findMyTicketRows(long accountId, String status, String q, Pageable page);

    @Query("SELECT count(t) " + OWNED_FROM + FILTER)
    long countMyTickets(long accountId, String status, String q);

    @EntityGraph(
            attributePaths = {"bookingDetail.booking", "ticketType", "show.event", "show.venue"})
    @Query("SELECT t " + OWNED_FROM + " AND t.ticketCode=:code")
    Optional<Ticket> findMyTicketDetail(long accountId, String code);

    @Query(
            "SELECT "
                    + EFFECTIVE_STATUS
                    + " as status,count(t) as quantity "
                    + OWNED_FROM
                    + " GROUP BY "
                    + EFFECTIVE_STATUS)
    List<TicketStatusCountRow> countMyTicketsByStatus(long accountId);

    @Query("SELECT count(t) FROM Ticket t WHERE t.bookingDetail.bookingDetailId=:id")
    long countIssued(long id);

    @Modifying
    @Query(
            value =
                    "UPDATE tickets t SET status='CANCELLED',version=version+1 FROM booking_details d"
                            + " WHERE t.booking_detail_id=d.booking_detail_id AND d.booking_id=:bookingId"
                            + " AND t.status<>'CANCELLED'",
            nativeQuery = true)
    int cancelForRefundedBooking(@Param("bookingId") long bookingId);
}
