package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.AdminPayoutRequest.*;
import nhom03.natfuticket.dto.request.AdminPayoutSearchRequest;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.AdminPayoutResponse;
import nhom03.natfuticket.dto.response.AdminPayoutResponse.*;
import nhom03.natfuticket.entity.AdminAuditLog;
import nhom03.natfuticket.entity.Payout;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.repository.AdminAuditLogRepository;
import nhom03.natfuticket.repository.AdminPayoutRepository;
import nhom03.natfuticket.repository.AdminPayoutRepository.Settlement;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.AdminPayoutService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly = true)
@PreAuthorize("hasRole('ADMIN')")
public class AdminPayoutServiceImpl implements AdminPayoutService {
    private final EventRepository events;
    private final AdminPayoutRepository payouts;
    private final AdminAuditLogRepository logs;
    private final AdminAuditService audit;
    private final ZoneId zone;
    private final Duration delay;

    public AdminPayoutServiceImpl(
            EventRepository events,
            AdminPayoutRepository payouts,
            AdminAuditLogRepository logs,
            AdminAuditService audit,
            @Value("${app.events.time-zone}") String zone,
            @Value("${app.payout.wait-hours:48}") long hours) {
        this.events = events;
        this.payouts = payouts;
        this.logs = logs;
        this.audit = audit;
        this.zone = ZoneId.of(zone);
        delay = Duration.ofHours(Math.max(0, hours));
    }

    private List<Settlement> query(AdminPayoutSearchRequest r, int limit, long skip) {
        var range = AdminDateRange.parse(r.from(), r.to(), zone, false);
        return payouts.settlements(
                0,
                Instant.now().minus(delay),
                Objects.toString(r.q(), "").strip(),
                Objects.toString(r.status(), ""),
                range.fromTime(),
                range.untilTime(),
                limit,
                skip);
    }

    @Override
    public Overview search(AdminPayoutSearchRequest r) {
        int size = r.size() == null ? 10 : r.size(), page = r.page() == null ? 0 : r.page();
        var rows = query(r, size, (long) page * size);
        if (rows.isEmpty() && page > 0) {
            page = 0;
            rows = query(r, size, 0);
        }
        var first = rows.isEmpty() ? null : rows.getFirst();
        long total = first == null ? 0 : first.getRecords();
        var result =
                new AdminPageResponse<>(
                        rows.stream().map(s -> item(s, s.getBlocker())).toList(),
                        page,
                        size,
                        total,
                        (long) (page + 1) * size < total);
        if (first == null)
            return new Overview(result, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0);
        return new Overview(
                result,
                first.getPendingSum(),
                first.getProcessingSum(),
                first.getCompletedSum(),
                first.getBlockedCount());
    }

    @Override
    public byte[] export(AdminPayoutSearchRequest r) {
        var rows = query(r, 10001, 0);
        if (rows.size() > 10000)
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Vui lòng lọc tối đa 10.000 dòng mỗi lần xuất.");
        return AdminRevenueCsvExporter.payouts(rows, zone);
    }

    private Settlement read(long eventId) {
        if (eventId <= 0) throw missing();
        return payouts
                .settlements(eventId, Instant.now().minus(delay), "", "", null, null, 1, 0)
                .stream()
                .findFirst()
                .orElseThrow(AdminPayoutServiceImpl::missing);
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện đã kết thúc hoặc phiếu đối soát.");
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }

    private AdminPayoutResponse item(Settlement s, String blocker) {
        return new AdminPayoutResponse(
                s.getEventId(),
                s.getEventName(),
                s.getOrganizerName(),
                s.getEndedAt(),
                s.getPayoutId(),
                s.getPayoutCode(),
                s.getState(),
                s.getGross(),
                s.getFees(),
                s.getNet(),
                blocker,
                s.getTransferredAt());
    }

    // Nhật ký lưu dấu kiểm tra thay vì số tài khoản. Thay đổi người nhận làm mất hiệu lực phiếu
    // đang xử lý.
    private String fingerprint(Settlement s) {
        var data =
                String.join(
                        "\u001f",
                        String.valueOf(s.getEventId()),
                        String.valueOf(s.getGross()),
                        String.valueOf(s.getFees()),
                        String.valueOf(s.getTickets()),
                        String.valueOf(s.getEndedAt()),
                        s.getBank(),
                        s.getHolder(),
                        s.getAccount(),
                        String.valueOf(s.getBankUpdated()));
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public Detail detail(Long eventId, Long actor) {
        var s = read(eventId);
        List<AdminAuditLog> history =
                s.getPayoutId() == null
                        ? List.of()
                        : logs.findTop50ByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
                                "PAYOUT", s.getPayoutId());
        var last = history.isEmpty() ? null : history.getFirst();
        String key = fingerprint(s);
        String blocker = s.getBlocker();
        boolean processing = "PROCESSING".equals(s.getState());
        boolean owner =
                processing
                        && last != null
                        && "START".equals(last.getAction())
                        && actor.equals(last.getActorAccountId());
        if (processing && !owner)
            blocker = "Phiếu đã được tiếp nhận. Chỉ Admin bắt đầu chuyển khoản được xử lý tiếp.";
        else if ((processing || "PENDING".equals(s.getState()))
                && (last == null || !key.equals(last.getAfterValue())))
            blocker =
                    "Thông tin nhận tiền hoặc dữ liệu đối soát đã thay đổi. Kiểm tra sao kê trước"
                            + " khi xử lý lại.";
        boolean reveal = owner && blocker == null;
        return new Detail(
                item(s, blocker),
                s.getTickets(),
                s.getRefunded(),
                reveal ? s.getBank() : null,
                reveal ? s.getHolder() : null,
                reveal ? s.getAccount() : null,
                s.getTransactionCode(),
                last == null ? 0L : last.getId(),
                key,
                owner,
                history.stream()
                        .map(
                                h ->
                                        new History(
                                                h.getActorAccountId(),
                                                h.getAction(),
                                                h.getReason(),
                                                h.getCreatedAt()))
                        .toList());
    }

    private void lock(long eventId) {
        payouts.lockEvent(eventId).orElseThrow(AdminPayoutServiceImpl::missing);
        payouts.lockBank(eventId);
    }

    private Payout locked(Long id) {
        lock(payouts.eventId(id).orElseThrow(AdminPayoutServiceImpl::missing));
        return payouts.lockPayout(id).orElseThrow(AdminPayoutServiceImpl::missing);
    }

    private void calculate(Payout p, Settlement s) {
        check(s.getBlocker() == null, s.getBlocker());
        p.setTotalRevenue(s.getGross());
        p.setPlatformFee(s.getFees());
        p.setNetAmount(s.getNet());
    }

    private Detail save(
            Payout p, Long actor, String action, String reason, String before, String key) {
        payouts.saveAndFlush(p);
        audit.record(actor, "PAYOUT", p.getPayoutId(), action, reason, before, key);
        return detail(p.getEvent().getEventId(), actor);
    }

    @Override
    @Transactional
    public Detail create(Create r, Long actor) {
        lock(r.eventId());
        var s = read(r.eventId());
        check(
                "READY".equals(s.getState()) && fingerprint(s).equals(r.preview()),
                "Sự kiện đã thay đổi hoặc đã có phiếu. Vui lòng tải lại.");
        var p = new Payout();
        p.setEvent(events.getReferenceById(r.eventId()));
        p.setPayoutCode("NATFUP" + r.eventId());
        calculate(p, s);
        return save(p, actor, "CREATE", "Tạo phiếu đối soát", null, r.preview());
    }

    @Override
    @Transactional
    public Detail decide(Long id, String action, Decision r, Long actor) {
        var p = locked(id);
        var d = detail(p.getEvent().getEventId(), actor);
        check(r.revision().equals(d.revision()), "Phiếu đã thay đổi. Vui lòng tải lại.");
        var before = p.getStatus();
        String reason = r.reason() == null ? "" : r.reason().strip();
        switch (action) {
            case "start" -> {
                check(
                        before == PayoutStatusEnum.PENDING && d.item().blockedReason() == null,
                        "Phiếu chưa sẵn sàng hoặc đã được xử lý.");
                p.setStatus(PayoutStatusEnum.PROCESSING);
                reason = "Tiếp nhận chuyển khoản thủ công";
            }
            case "reject" -> {
                check(
                        before == PayoutStatusEnum.PENDING && !reason.isEmpty(),
                        "Chỉ từ chối phiếu chờ thanh toán và phải có lý do.");
                p.setStatus(PayoutStatusEnum.REJECTED);
            }
            case "reopen" -> {
                check(
                        before == PayoutStatusEnum.REJECTED && !reason.isEmpty(),
                        "Cần phiếu bị từ chối và lý do mở lại.");
                check(
                        d.preview().equals(r.preview()),
                        "Số liệu đã thay đổi. Vui lòng xem lại trước khi mở phiếu.");
                calculate(p, read(p.getEvent().getEventId()));
                p.setStatus(PayoutStatusEnum.PENDING);
            }
            case "reset" -> {
                check(
                        d.canProcess() && Boolean.TRUE.equals(r.verified()) && !reason.isEmpty(),
                        "Phải xác minh chưa chuyển tiền và ghi rõ lý do.");
                p.setStatus(PayoutStatusEnum.PENDING);
            }
            default -> throw missing();
        }
        return save(p, actor, action.toUpperCase(Locale.ROOT), reason, before.name(), d.preview());
    }

    @Override
    @Transactional
    public Detail confirm(Long id, Confirm r, Long actor) {
        var p = locked(id);
        String code = r.bankTransactionCode().toUpperCase(Locale.ROOT);
        var d = detail(p.getEvent().getEventId(), actor);
        if (p.getStatus() == PayoutStatusEnum.COMPLETED
                && code.equals(p.getBankTransactionCode())
                && p.getNetAmount().compareTo(r.actualAmount()) == 0
                && !d.history().isEmpty()
                && actor.equals(d.history().getFirst().actorId())) return d;
        check(
                d.canProcess()
                        && d.revision().equals(r.revision())
                        && d.item().blockedReason() == null,
                "Phiếu đã thay đổi hoặc bạn không được xác nhận. Kiểm tra lại sao kê.");
        check(r.actualAmount().compareTo(p.getNetAmount()) == 0, "Số tiền thực chuyển không khớp.");
        check(
                !r.transferredAt()
                        .isBefore(
                                d.history()
                                        .getFirst()
                                        .createdAt()
                                        .truncatedTo(java.time.temporal.ChronoUnit.MINUTES)),
                "Thời gian chuyển phải từ lúc tiếp nhận phiếu.");
        check(
                !payouts.existsByBankTransactionCodeIgnoreCase(code),
                "Mã giao dịch đã được ghi nhận.");
        p.setBankTransactionCode(code);
        p.setTransferredAt(r.transferredAt());
        p.setNotes(r.notes());
        p.setStatus(PayoutStatusEnum.COMPLETED);
        return save(
                p,
                actor,
                "CONFIRM",
                r.notes() == null || r.notes().isBlank() ? "Đã kiểm tra sao kê" : r.notes(),
                "PROCESSING",
                "COMPLETED");
    }
}
