package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.repository.AdminEventRepository;
import nhom03.natfuticket.repository.AdminPayoutRepository;
import nhom03.natfuticket.repository.AdminReportRepository;
import nhom03.natfuticket.repository.AdminUserRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

class AdminReportServiceImplTest {
    private final AdminReportRepository reports = mock(AdminReportRepository.class);
    private final AdminReportServiceImpl service =
            new AdminReportServiceImpl(
                    reports,
                    mock(AdminPayoutRepository.class),
                    mock(AdminUserRepository.class),
                    mock(AdminEventRepository.class),
                    "Asia/Ho_Chi_Minh");
    private final AdminRevenueRequest period = new AdminRevenueRequest("2024-02-29", "2024-02-29");

    private void totals(
            String start, String end, String gross, String refunds, String fees, String paid) {
        var total = mock(AdminReportRepository.Totals.class);
        when(total.getGrossAmount()).thenReturn(new BigDecimal(gross));
        when(total.getRefundedBookingAmount()).thenReturn(new BigDecimal(refunds));
        var settlement = mock(AdminReportRepository.SettlementTotals.class);
        when(settlement.getRecordedPlatformFees()).thenReturn(new BigDecimal(fees));
        when(settlement.getPaidOutAmount()).thenReturn(new BigDecimal(paid));
        when(reports.totals(Instant.parse(start), Instant.parse(end))).thenReturn(total);
        when(reports.settlements(Instant.parse(start), Instant.parse(end))).thenReturn(settlement);
    }

    private void baseline() {
        totals(
                "2024-02-28T17:00:00Z",
                "2024-02-29T17:00:00Z",
                "10000000",
                "1000000",
                "900000",
                "5000000");
        totals(
                "2024-02-27T17:00:00Z",
                "2024-02-28T17:00:00Z",
                "7000000",
                "1000000",
                "1200000",
                "0");
    }

    @Test
    void reconcilesNetSalesAndComparesWithPreviousVietnamDay() {
        baseline();
        var report = service.revenue(period);
        assertEquals(new BigDecimal("9000000"), report.netSales());
        assertEquals(new BigDecimal("3100000"), report.pendingPayout());
        assertEquals("2024-02-28", report.comparison().previousFrom());
        assertEquals(new BigDecimal("50.00"), report.comparison().netSalesChangePercent());
        assertEquals(new BigDecimal("-25.00"), report.comparison().platformRevenueChangePercent());
    }

    @ParameterizedTest
    @CsvSource({
        "CANCELLED,110,-20,CANCELLED",
        "COMPLETED,100,-10,NEGATIVE_BALANCE",
        "PUBLISHED,90,0,SETTLED",
        "COMPLETED,10,80,PENDING_PAYOUT",
        "PUBLISHED,10,80,WAITING_EVENT_END"
    })
    void derivesEventStatusFromBalanceAndLifecycle(
            String state, String paid, String balance, String expected) {
        baseline();
        var event = mock(AdminReportRepository.EventTotals.class);
        when(event.getEventStatus()).thenReturn(state);
        when(event.getNetGmv()).thenReturn(new BigDecimal("100"));
        when(event.getPlatformRevenue()).thenReturn(BigDecimal.TEN);
        when(event.getPaidToOrganizer()).thenReturn(new BigDecimal(paid));
        when(reports.eventReconciliations(any(), any())).thenReturn(List.of(event));
        var row = service.revenue(period).eventReconciliations().getFirst();
        assertEquals(new BigDecimal(balance), row.pendingPayout());
        assertEquals(expected, row.status());
    }

    @Test
    void conflictingDateAliasesAreRejectedBeforeQuery() {
        var request = new AdminRevenueRequest("2024-02-01", "2024-02-29", "2024-02-02", null);
        assertEquals(
                HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, () -> service.revenue(request))
                        .getStatusCode());
        verifyNoInteractions(reports);
    }
}
