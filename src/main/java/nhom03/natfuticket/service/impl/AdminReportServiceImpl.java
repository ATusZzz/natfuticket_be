package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.dto.response.AdminDashboardResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.AdminReportService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;

@Service
@Transactional(readOnly = true)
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
        var range = AdminDateRange.parse(request.from(), request.to(), zone, true);
        var total = reports.totals(range.fromTime(), range.untilTime());
        var fees = reports.settlements(range.fromTime(), range.untilTime());
        var daily =
                reports.daily(range.fromTime(), range.untilTime(), zone.getId()).stream()
                        .map(
                                day ->
                                        new AdminRevenueResponse.Daily(
                                                day.getDay(),
                                                day.getGrossAmount(),
                                                day.getRefundedBookingAmount(),
                                                day.getGrossAmount()
                                                        .subtract(day.getRefundedBookingAmount())))
                        .toList();
        var settlements =
                payouts
                        .findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescPayoutIdDesc(
                                range.fromTime(), range.untilTime(), PageRequest.of(0, 100))
                        .stream()
                        .map(
                                p ->
                                        new AdminRevenueResponse.Settlement(
                                                p.getPayoutId(),
                                                p.getEvent().getTitle(),
                                                p.getTotalRevenue(),
                                                p.getPlatformFee(),
                                                p.getNetAmount(),
                                                p.getStatus().name(),
                                                p.getCreatedAt(),
                                                p.getTransferredAt()))
                        .toList();
        return new AdminRevenueResponse(
                range.from().toString(),
                range.to().toString(),
                zone.getId(),
                total.getGrossAmount(),
                total.getRefundedBookingAmount(),
                total.getGrossAmount().subtract(total.getRefundedBookingAmount()),
                fees.getRecordedPlatformFees(),
                fees.getPaidOutAmount(),
                total.getSuccessfulPayments(),
                reports.tickets(range.fromTime(), range.untilTime()),
                daily,
                settlements);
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
