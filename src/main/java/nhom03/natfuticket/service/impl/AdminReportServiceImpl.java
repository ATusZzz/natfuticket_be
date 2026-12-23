package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.AdminRevenueExportRequest;
import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.dto.response.AdminDashboardResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse.*;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.AdminReportService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportServiceImpl implements AdminReportService {
    private final AdminReportRepository reports;
    private final AdminPayoutRepository payouts;
    private final AdminUserRepository users;
    private final AdminEventRepository events;
    private final ZoneId zone;

    public AdminReportServiceImpl(
            AdminReportRepository reports,
            AdminPayoutRepository payouts,
            AdminUserRepository users,
            AdminEventRepository events,
            @Value("${app.events.time-zone}") String zone) {
        this.reports = reports;
        this.payouts = payouts;
        this.users = users;
        this.events = events;
        this.zone = ZoneId.of(zone);
    }

    @Override
    public AdminRevenueResponse revenue(AdminRevenueRequest request) {
        var source = request.filterSource();
        var requested = requestedRange(request);
        var range = throughToday(requested);
        var total = reports.totals(range.fromTime(), range.untilTime(), source);
        var fees = reports.settlements(range.fromTime(), range.untilTime(), source);
        var netSales = total.getGrossAmount().subtract(total.getRefundedBookingAmount());
        var daily =
                reports.daily(range.fromTime(), range.untilTime(), source, zone.getId())
                        .stream()
                        .map(
                                day ->
                                        new Daily(
                                                day.getDay(),
                                                day.getGrossAmount(),
                                                day.getRefundedBookingAmount(),
                                                day.getGrossAmount()
                                                        .subtract(day.getRefundedBookingAmount()),
                                                day.getPlatformRevenue()))
                        .toList();
        var settlements =
                payouts
                        .reportPayouts(
                                range.fromTime(), range.untilTime(), source, PageRequest.of(0, 100))
                        .stream()
                        .map(
                                p ->
                                        new Settlement(
                                                p.getPayoutId(),
                                                p.getEvent().getTitle(),
                                                p.getTotalRevenue(),
                                                p.getPlatformFee(),
                                                p.getNetAmount(),
                                                p.getStatus().name(),
                                                p.getCreatedAt(),
                                                p.getTransferredAt()))
                        .toList();
        var methods =
                reports.paymentMethods(range.fromTime(), range.untilTime(), source).stream()
                        .map(
                                m ->
                                        new PaymentMethod(
                                                m.getMethod(),
                                                m.getNetSales(),
                                                m.getTransactionCount()))
                        .toList();
        var rows = reconciliations(range, source);
        return new AdminRevenueResponse(
                requested.from().toString(),
                requested.to().toString(),
                zone.getId(),
                total.getGrossAmount(),
                total.getRefundedBookingAmount(),
                netSales,
                fees.getRecordedPlatformFees(),
                fees.getPaidOutAmount(),
                total.getSuccessfulPayments(),
                reports.tickets(range.fromTime(), range.untilTime(), source),
                daily,
                settlements,
                pending(netSales, fees.getRecordedPlatformFees(), fees.getPaidOutAmount()),
                compare(range, netSales, fees.getRecordedPlatformFees(), source),
                methods,
                rows,
                periods(daily, range, ChronoUnit.WEEKS),
                periods(daily, range, ChronoUnit.MONTHS),
                source,
                rows.stream().map(EventReconciliation::estimatedPlatformFee)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Override
    public byte[] export(AdminRevenueRequest request, AdminRevenueExportRequest export) {
        var source = request.filterSource();
        var range = throughToday(requestedRange(request));
        return switch (export.type()) {
            case "summary_by_event" -> AdminRevenueCsvExporter.events(reconciliations(range, source));
            case "transaction_details" -> {
                try (var rows = reports.transactions(range.fromTime(), range.untilTime(), source)) {
                    yield AdminRevenueCsvExporter.transactions(rows, zone);
                }
            }
            default ->
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "Loại báo cáo không hợp lệ.");
        };
    }

    private AdminDateRange requestedRange(AdminRevenueRequest request) {
        return AdminDateRange.parse(
                dateParameter(request.from(), request.startDate()),
                dateParameter(request.to(), request.endDate()),
                zone,
                true);
    }

    private String dateParameter(String original, String alias) {
        if (original != null && alias != null && !original.equals(alias)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Các tham số của cùng một mốc ngày phải trùng nhau.");
        }
        return original != null ? original : alias;
    }

    // Giữ from/to của bộ lọc cũ. Khoảng nằm hoàn toàn trong tương lai không có dữ liệu.
    private AdminDateRange throughToday(AdminDateRange range) {
        LocalDate today = LocalDate.now(zone);
        if (!range.to().isAfter(today)) return range;
        return new AdminDateRange(
                range.from(),
                today,
                range.fromTime(),
                today.plusDays(1).atStartOfDay(zone).toInstant());
    }

    private Comparison compare(
            AdminDateRange range, BigDecimal netSales, BigDecimal fees, String source) {
        long days = ChronoUnit.DAYS.between(range.from(), range.to()) + 1;
        if (days <= 0) return new Comparison(null, null, null, null);
        var previousFrom = range.from().minusDays(days);
        var start = previousFrom.atStartOfDay(zone).toInstant();
        var previous = reports.totals(start, range.fromTime(), source);
        var previousFees = reports.settlements(start, range.fromTime(), source);
        return new Comparison(
                previousFrom.toString(),
                range.from().minusDays(1).toString(),
                percentChange(
                        netSales,
                        previous.getGrossAmount().subtract(previous.getRefundedBookingAmount())),
                percentChange(fees, previousFees.getRecordedPlatformFees()));
    }

    private BigDecimal percentChange(BigDecimal current, BigDecimal previous) {
        if (previous.signum() == 0) return null;
        return current.subtract(previous)
                .movePointRight(2)
                .divide(previous, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal pending(BigDecimal net, BigDecimal fees, BigDecimal paid) {
        return net.subtract(fees).subtract(paid);
    }

    private List<EventReconciliation> reconciliations(AdminDateRange range, String source) {
        return reports.eventReconciliations(range.fromTime(), range.untilTime(), source).stream()
                .map(
                        row -> {
                            var pending =
                                    pending(
                                            row.getNetGmv(),
                                            row.getPlatformRevenue(),
                                            row.getPaidToOrganizer());
                            return new EventReconciliation(
                                    row.getEventId(),
                                    row.getEventName(),
                                    row.getOrganizerName(),
                                    row.getTicketsSold(),
                                    row.getNetGmv(),
                                    row.getPlatformRevenue(),
                                    row.getPaidToOrganizer(),
                                    pending,
                                    row.getMixedSources()
                                            ? "MIXED"
                                            : reconciliationStatus(
                                                    EventStatusEnum.valueOf(row.getEventStatus()),
                                                    pending),
                                    row.getTotalTickets(),
                                    row.getEstimatedPlatformFee(),
                                    row.getMixedSources());
                        })
                .toList();
    }

    private String reconciliationStatus(EventStatusEnum event, BigDecimal balance) {
        if (event == EventStatusEnum.CANCELLED) return "CANCELLED";
        if (balance.signum() < 0) return "NEGATIVE_BALANCE";
        if (balance.signum() == 0) return "SETTLED";
        return event == EventStatusEnum.COMPLETED ? "PENDING_PAYOUT" : "WAITING_EVENT_END";
    }

    private List<Period> periods(List<Daily> daily, AdminDateRange range, ChronoUnit unit) {
        var firstDay =
                unit == ChronoUnit.WEEKS
                        ? TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)
                        : TemporalAdjusters.firstDayOfMonth();
        var groups =
                daily.stream()
                        .collect(
                                Collectors.groupingBy(
                                        day -> LocalDate.parse(day.day()).with(firstDay),
                                        TreeMap::new,
                                        Collectors.toList()));
        return groups.entrySet().stream()
                .map(
                        entry -> {
                            LocalDate start = entry.getKey();
                            LocalDate end = start.plus(1, unit).minusDays(1);
                            BigDecimal gross = BigDecimal.ZERO;
                            BigDecimal refunded = BigDecimal.ZERO;
                            BigDecimal fees = BigDecimal.ZERO;
                            for (Daily day : entry.getValue()) {
                                gross = gross.add(day.grossAmount());
                                refunded = refunded.add(day.refundedBookingAmount());
                                fees = fees.add(day.platformRevenue());
                            }
                            return new Period(
                                    (start.isBefore(range.from()) ? range.from() : start)
                                            .toString(),
                                    (end.isAfter(range.to()) ? range.to() : end).toString(),
                                    gross,
                                    refunded,
                                    gross.subtract(refunded),
                                    fees);
                        })
                .toList();
    }

    @Override
    public AdminDashboardResponse dashboard() {
        return new AdminDashboardResponse(
                users.count(),
                users.countByIsActiveTrue(),
                events.countByStatus(EventStatusEnum.PENDING_REVIEW),
                events.countByStatus(EventStatusEnum.PUBLISHED),
                revenue(new AdminRevenueRequest(null, null)));
    }
}
