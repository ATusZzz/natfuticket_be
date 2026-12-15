package nhom03.natfuticket.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.entity.SystemSettings;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.entity.Venue;
import nhom03.natfuticket.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC 23–25, 27–28, 31: read models, ownership and boundary conditions. */
@ExtendWith(MockitoExtension.class)
class OrganizerReportingTests {
    @Mock EventRepository events;
    @Mock ShowRepository shows;
    @Mock TicketTypeRepository ticketTypes;
    @Mock OrganizerRevenueRepository revenue;
    @Mock SystemSettingsRepository settings;
    @Mock OrganizerStatisticsRepository statistics;
    @InjectMocks EventServiceImpl service;

    @BeforeEach
    void owner() {
        User owner = new User(); owner.setUserId(7L);
        Event event = new Event(); event.setEventId(11L); event.setOrganizer(owner);
        lenient().when(events.findById(11L)).thenReturn(Optional.of(event));
    }

    @Test
    void emptyEventListDoesNotFetchShowSummaries() {
        assertTrue(service.getOrganizerEvents(7L, null).isEmpty());
        verify(events).findByOrganizerAndStatus(7L, null);
        verifyNoInteractions(shows);
    }

    @Test
    void otherOrganizerCannotAccessAnyEventReport() {
        assertForbidden(() -> service.getTicketQuantities(11L, 8L));
        assertForbidden(() -> service.getTicketSalesStatuses(11L, 8L));
        assertForbidden(() -> service.getEventRevenue(11L, 8L));
        assertForbidden(() -> service.getEventStatistics(11L, 8L, null, null));
        assertForbidden(() -> service.getCheckInProgress(11L, 8L));
        verifyNoInteractions(ticketTypes, revenue, settings, statistics, shows);
    }

    @Test
    void quantitySubtractsHeldAndSoldAndNeverReportsNegativeStock() {
        when(shows.findAllByEventId(11L)).thenReturn(List.of(show()));
        var rows = List.of(quantity(1L, 100, 30, 15L, null, null), quantity(2L, 10, 8, 5L, null, null));
        when(ticketTypes.findTicketQuantitiesByEventId(11L)).thenReturn(rows);
        var items = service.getTicketQuantities(11L, 7L).shows().getFirst().ticketTypes();
        assertEquals(55, items.get(0).availableQuantity());
        assertEquals(15, items.get(0).heldQuantity());
        assertEquals(0, items.get(1).availableQuantity());
    }

    @Test
    void salesStatusRespectsTimeBeforeStockAndUsesSoldNotHeldForPercentage() {
        Instant now = Instant.now();
        when(shows.findAllByEventId(11L)).thenReturn(List.of(show()));
        var rows = List.of(
                quantity(1L, 100, 50, 50L, now.plusSeconds(3600), null),
                quantity(2L, 100, 50, 50L, now.minusSeconds(7200), now.minusSeconds(3600)),
                quantity(3L, 100, 50, 50L, now.minusSeconds(3600), now.plusSeconds(3600)),
                quantity(4L, 100, 40, 10L, now.minusSeconds(3600), now.plusSeconds(3600)),
                quantity(5L, 0, 0, 0L, null, null));
        when(ticketTypes.findTicketQuantitiesByEventId(11L)).thenReturn(rows);
        var items = service.getTicketSalesStatuses(11L, 7L).shows().getFirst().ticketTypes();
        assertEquals(List.of("NOT_OPEN", "ENDED", "SOLD_OUT", "OPEN", "SOLD_OUT"),
                items.stream().map(item -> item.status()).toList());
        assertEquals(40, items.get(3).soldPercentage());
        assertEquals(50, items.get(3).remainingQuantity());
        assertEquals(0, items.get(4).soldPercentage());
    }

    @Test
    void revenueGroupsTicketTypesAndRoundsFeeOnceOnTotal() {
        OrganizerRevenueRow a = revenueRow(5L, 1L, "1001");
        OrganizerRevenueRow b = revenueRow(5L, 2L, "1000");
        OrganizerRevenueRow c = revenueRow(6L, 3L, "99");
        when(revenue.findRevenueByEventId(11L)).thenReturn(List.of(a, b, c));
        SystemSettings config = new SystemSettings(); config.setPlatformFeePercent(new BigDecimal("2.5"));
        when(settings.findById(1L)).thenReturn(Optional.of(config));
        var result = service.getEventRevenue(11L, 7L);
        assertEquals(0, new BigDecimal("2100").compareTo(result.totalRevenue()));
        assertEquals(0, new BigDecimal("53").compareTo(result.platformFee()));
        assertEquals(0, new BigDecimal("2047").compareTo(result.netRevenue()));
        assertEquals(2, result.shows().size());
        assertEquals(2, result.shows().getFirst().ticketTypes().size());
    }

    @Test
    void statisticsUsesVietnamDayBoundariesAndRejectsReversedRange() {
        LocalDate from = LocalDate.of(2027, 2, 1), to = LocalDate.of(2027, 2, 3);
        var totals = mock(OrganizerStatisticsRepository.Totals.class);
        when(totals.getIssuedQuantity()).thenReturn(100L);
        when(totals.getSoldQuantity()).thenReturn(40L);
        when(totals.getCheckedInQuantity()).thenReturn(10L);
        when(statistics.findTotals(11L)).thenReturn(totals);
        var result = service.getEventStatistics(11L, 7L, from, to);
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        verify(statistics).findDailySales(11L, from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant());
        assertEquals(25, result.checkInPercentage());
        assertEquals(100, result.issuedTickets());
        var error = assertThrows(ResponseStatusException.class, () -> service.getEventStatistics(11L, 7L, to, from));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void progressHandlesZeroAndReportsRemainingAndRoundedPercentage() {
        var totals = mock(OrganizerStatisticsRepository.CheckInTotals.class);
        when(statistics.findCheckInTotals(11L)).thenReturn(totals);
        when(totals.getValidTickets()).thenReturn(0L);
        when(totals.getCheckedInTickets()).thenReturn(0L);
        assertEquals(0, service.getCheckInProgress(11L, 7L).percentage());
        when(totals.getValidTickets()).thenReturn(3L);
        when(totals.getCheckedInTickets()).thenReturn(1L);
        var progress = service.getCheckInProgress(11L, 7L);
        assertEquals(2, progress.remainingTickets());
        assertEquals(33, progress.percentage());
    }

    private static void assertForbidden(Runnable action) {
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }

    private static Show show() {
        Venue venue = new Venue(); venue.setName("Hội trường");
        Show show = new Show(); show.setShowId(5L); show.setVenue(venue); return show;
    }

    private static TicketTypeQuantityRow quantity(Long id, int total, int sold, long held, Instant start, Instant end) {
        var row = mock(TicketTypeQuantityRow.class);
        when(row.getShowId()).thenReturn(5L);
        when(row.getTicketTypeId()).thenReturn(id);
        when(row.getTotalQuantity()).thenReturn(total);
        when(row.getSoldQuantity()).thenReturn(sold);
        when(row.getHeldQuantity()).thenReturn(held);
        lenient().when(row.getSaleStartAt()).thenReturn(start);
        lenient().when(row.getSaleEndAt()).thenReturn(end);
        return row;
    }

    private static OrganizerRevenueRow revenueRow(Long showId, Long ticketId, String amount) {
        var row = mock(OrganizerRevenueRow.class);
        when(row.getShowId()).thenReturn(showId);
        when(row.getTicketTypeId()).thenReturn(ticketId);
        when(row.getRevenue()).thenReturn(new BigDecimal(amount));
        return row;
    }
}
