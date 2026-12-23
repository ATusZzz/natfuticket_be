package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payout;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AdminPayoutRepository extends JpaRepository<Payout, Long> {
    @Query(value = "SELECT event_id FROM events WHERE event_id=:id FOR UPDATE", nativeQuery = true)
    Optional<Long> lockEvent(long id);

    @Query(
            value = "SELECT payment_info_id FROM event_payment_infos WHERE event_id=:id FOR UPDATE",
            nativeQuery = true)
    Optional<Long> lockBank(long id);

    @Query(value = "SELECT event_id FROM payouts WHERE payout_id=:id", nativeQuery = true)
    Optional<Long> eventId(long id);

    @Query(value = "SELECT * FROM payouts WHERE payout_id=:id FOR UPDATE", nativeQuery = true)
    Optional<Payout> lockPayout(long id);

    boolean existsByBankTransactionCodeIgnoreCase(String code);

    interface Settlement {
        Long getEventId();

        String getEventName();

        String getOrganizerName();

        Instant getEndedAt();

        Long getPayoutId();

        String getPayoutCode();

        String getState();

        Instant getTransferredAt();

        String getTransactionCode();

        BigDecimal getGross();

        BigDecimal getFees();

        BigDecimal getNet();

        BigDecimal getRefunded();

        long getTickets();

        String getBlocker();

        String getBank();

        String getHolder();

        String getAccount();

        Instant getBankUpdated();

        long getRecords();

        BigDecimal getPendingSum();

        BigDecimal getProcessingSum();

        BigDecimal getCompletedSum();

        long getBlockedCount();
    }

    // Một dòng cho mỗi đơn trước khi cộng tiền. Không nhân số tiền theo số loại vé.
    @Query(
            value =
                    """
WITH scope AS (
  SELECT e.event_id, e.title, u.full_name, e.status, last_show.ended
  FROM events e JOIN users u ON u.user_id=e.organizer_id
  LEFT JOIN LATERAL (
    SELECT max(s.end_time) ended FROM shows s
    WHERE s.event_id=e.event_id AND s.status <> 'CANCELLED'
  ) last_show ON true
  LEFT JOIN payouts p ON p.event_id=e.event_id
  WHERE (:eventId=0 OR e.event_id=:eventId)
    AND (p.payout_id IS NOT NULL OR (e.status IN ('PUBLISHED','COMPLETED') AND last_show.ended<=now()))
    AND (:q='' OR strpos(lower(concat_ws(' ',e.title,u.full_name,p.payout_code,p.bank_transaction_code)),lower(:q))>0)
    AND (cast(:since as timestamptz) IS NULL OR last_show.ended>=:since)
    AND (cast(:until as timestamptz) IS NULL OR last_show.ended<:until)
), lines AS (
  SELECT s.event_id,d.booking_id,sum(d.quantity) qty,sum(d.subtotal) subtotal,
         bool_or(s.status='CANCELLED') cancelled
  FROM scope e JOIN shows s ON s.event_id=e.event_id
  JOIN ticket_types t ON t.show_id=s.show_id JOIN booking_details d ON d.ticket_type_id=t.ticket_type_id
  GROUP BY s.event_id,d.booking_id
), paid AS (
  SELECT p.booking_id,count(*) n,sum(p.amount) amount
  FROM payments p WHERE p.status='SUCCESS' AND p.booking_id IN (SELECT booking_id FROM lines)
  GROUP BY p.booking_id
), issues AS (
  SELECT DISTINCT r.booking_id FROM payment_receipts r
  LEFT JOIN refunds f ON f.receipt_id=r.receipt_id
  JOIN bookings b ON b.booking_id=r.booking_id
  WHERE r.booking_id IN (SELECT booking_id FROM lines) AND (
    r.status='REVIEW_REQUIRED' OR (r.status='REFUND_REQUIRED' AND f.refund_id IS NULL)
    OR (f.refund_id IS NOT NULL AND (f.status<>'SUCCEEDED' OR f.amount<>r.amount
       OR (r.payment_id IS NOT NULL AND b.status<>'REFUNDED'))))
), sales AS (
  SELECT l.event_id,
    sum(p.amount) FILTER (WHERE b.status='CONFIRMED') gross,
    sum(b.platform_fee_amount) FILTER (WHERE b.status='CONFIRMED') fees,
    sum(l.qty) FILTER (WHERE b.status='CONFIRMED') tickets,
    sum(p.amount) FILTER (WHERE b.status='REFUNDED') refunded,
    bool_or(i.booking_id IS NOT NULL OR b.status='PENDING'
      OR (p.n IS NOT NULL AND b.status NOT IN ('CONFIRMED','REFUNDED'))
      OR (b.status IN ('CONFIRMED','REFUNDED') AND
       (coalesce(p.n,0)<>1 OR p.amount<>b.total_amount OR b.total_amount<>b.subtotal+b.platform_fee_amount
        OR b.platform_fee_amount<0 OR b.subtotal<>l.subtotal OR (b.status='CONFIRMED' AND l.cancelled)))) problem
  FROM lines l JOIN bookings b ON b.booking_id=l.booking_id
  LEFT JOIN paid p ON p.booking_id=l.booking_id LEFT JOIN issues i ON i.booking_id=l.booking_id
  GROUP BY l.event_id
), amounts AS (
  SELECT e.*,p.payout_id,p.payout_code,p.status AS phase,p.transferred_at,p.bank_transaction_code,
    coalesce(s.tickets,0) tickets,coalesce(s.refunded,0) refunded,
    CASE WHEN p.status='REJECTED' THEN coalesce(s.gross,0) ELSE coalesce(p.total_revenue,s.gross,0) END gross,
    CASE WHEN p.status='REJECTED' THEN coalesce(s.fees,0) ELSE coalesce(p.platform_fee,s.fees,0) END fees,
    CASE WHEN p.status='REJECTED' THEN coalesce(s.gross-s.fees,0) ELSE coalesce(p.net_amount,s.gross-s.fees,0) END net,
    CASE WHEN :eventId>0 THEN b.bank_name END bank_name,
    CASE WHEN :eventId>0 THEN b.account_holder_name END account_holder_name,
    CASE WHEN :eventId>0 THEN b.account_number END account_number,b.updated_at,
    CASE WHEN p.status='COMPLETED' THEN NULL
      WHEN e.status NOT IN ('PUBLISHED','COMPLETED') OR e.ended IS NULL OR e.ended>:cutoff THEN 'Chưa đủ điều kiện sau suất diễn cuối hoặc sự kiện đã bị hủy.'
      WHEN s.problem THEN 'Có đơn, thanh toán hoặc hoàn tiền cần kiểm tra.'
      WHEN coalesce(s.gross-s.fees,0)<=0 THEN 'Không có doanh thu cần chuyển.'
      WHEN s.gross>9007199254740991 THEN 'Số tiền vượt giới hạn hiển thị an toàn.'
      WHEN trunc(s.gross-s.fees)<>s.gross-s.fees THEN 'Số tiền chuyển phải là số nguyên VND.'
      WHEN coalesce(trim(b.bank_name),'')='' OR coalesce(trim(b.account_holder_name),'')=''
        OR coalesce(b.account_number,'') !~ '^[0-9]{1,50}$' THEN 'Thiếu hoặc sai thông tin nhận tiền của BTC.'
      WHEN p.status IN ('PENDING','PROCESSING') AND (p.total_revenue<>s.gross OR p.platform_fee<>s.fees)
        THEN 'Số tiền đã thay đổi. Cần đối chiếu lại phiếu.'
    END blocker
  FROM scope e LEFT JOIN sales s ON s.event_id=e.event_id
  LEFT JOIN payouts p ON p.event_id=e.event_id
  LEFT JOIN event_payment_infos b ON b.event_id=e.event_id
), states AS (
  SELECT *,coalesce(phase,CASE WHEN blocker IS NULL THEN 'READY' ELSE 'BLOCKED' END) state FROM amounts
), totals AS (
  SELECT *, coalesce(sum(net) FILTER (WHERE phase='PENDING') OVER (),0) AS pending_sum,
    coalesce(sum(net) FILTER (WHERE phase='PROCESSING') OVER (),0) AS processing_sum,
    coalesce(sum(net) FILTER (WHERE phase='COMPLETED') OVER (),0) AS completed_sum,
    count(*) FILTER (WHERE blocker IS NOT NULL OR phase='REJECTED') OVER () AS blocked_count
  FROM states WHERE (:state='' OR state=:state OR (:state='CANDIDATE' AND phase IS NULL)
   OR (:state='OPEN' AND phase IN ('PENDING','PROCESSING','REJECTED')))
)
SELECT event_id AS "eventId",title AS "eventName",full_name AS "organizerName",ended AS "endedAt",
  payout_id AS "payoutId",payout_code AS "payoutCode",state,transferred_at AS "transferredAt",
  bank_transaction_code AS "transactionCode",gross,fees,net,tickets,refunded,blocker,
  bank_name AS bank,account_holder_name AS holder,account_number AS account,updated_at AS "bankUpdated",
  count(*) OVER () AS records,pending_sum AS "pendingSum",processing_sum AS "processingSum",
  completed_sum AS "completedSum",blocked_count AS "blockedCount"
FROM totals
ORDER BY ended DESC NULLS LAST,event_id DESC LIMIT :maxRows OFFSET :skip
""",
            nativeQuery = true)
    List<Settlement> settlements(
            long eventId,
            Instant cutoff,
            String q,
            String state,
            Instant since,
            Instant until,
            int maxRows,
            long skip);

    @Query(value = "SELECT * FROM payouts WHERE created_at >= :from AND created_at < :until AND "
            + AdminReportRepository.PAYOUT_SCOPE
            + " ORDER BY created_at DESC, payout_id DESC", nativeQuery = true)
    List<Payout> reportPayouts(Instant from, Instant until, String source, Pageable pageable);
}
