package nhom03.natfuticket.service.impl;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import java.time.Instant;
import nhom03.natfuticket.service.EventCompletionRules;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import nhom03.natfuticket.dto.request.CheckInRequest;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.enums.TicketStatusEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.service.StaffEventService;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.repository.TicketRepository;
import nhom03.natfuticket.service.TicketQrService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC 37–38: manual and QR check-in use the same authorization and ticket rules. */
@ExtendWith(MockitoExtension.class)
class OrganizerCheckInTests {
    @Mock TicketRepository tickets;
    @Mock AccountRepository accounts;
    @Mock StaffEventService staffEvents;
    @Mock TicketQrService qr;
    @InjectMocks CheckInServiceImpl service;
    private Event event;
    private Ticket ticket;
    private Account organizer;
    private final CheckInRequest manual = new CheckInRequest(11L, 33L, " #TICKET-1 ", null);

    @BeforeEach
    void fixture() {
        organizer = new Account(); organizer.setAccountId(7L); organizer.setRole(RoleEnum.ORGANIZER);
        User owner = new User(); owner.setAccount(organizer);
        event = new Event(); event.setEventId(11L); event.setTitle("Sự kiện"); event.setOrganizer(owner); event.setStartDate(Instant.now().minus(2, ChronoUnit.DAYS));
        event.setStatus(EventStatusEnum.PUBLISHED);
        Show show = new Show(); show.setShowId(33L); show.setShowName("Suất 1"); show.setEvent(event);
        show.setStartTime(Instant.now().minusSeconds(3600));
        show.setEndTime(Instant.now().plusSeconds(3600));
        TicketType type = new TicketType(); type.setName("VIP");
        ticket = new Ticket(); ticket.setShow(show); ticket.setTicketType(type); ticket.setTicketCode("TICKET-1"); ticket.setHolderName("Người mua");
        lenient().when(tickets.findForCheckIn("TICKET-1")).thenReturn(Optional.of(ticket));
        lenient().when(accounts.findById(7L)).thenReturn(Optional.of(organizer));
    }

    @Test
    void manualCheckInMarksValidTicketOnceAndRejectsReplay() {
        var response = service.checkIn(manual, 7L);
        assertEquals("TICKET-1", response.ticketCode());
        assertEquals(TicketStatusEnum.USED, ticket.getStatus());
        assertTrue(ticket.getIsCheckedIn());
        assertNotNull(ticket.getCheckInTime());
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        verify(tickets, times(1)).save(ticket);
        verify(tickets, times(2)).findForCheckIn("TICKET-1");
    }

    @Test
    void qrRequiresVerifiedTokenAndMatchingStoredReference() {
        Claims claims = mock(Claims.class);
        when(qr.verifyToken("signed-token")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("TICKET-1");
        when(claims.get("qr_token_hash")).thenReturn("stored-hash");
        when(tickets.findForCheckInByQrReference("TICKET-1", "stored-hash")).thenReturn(Optional.of(ticket));
        service.checkIn(new CheckInRequest(11L, 33L, null, " signed-token "), 7L);
        verify(tickets).save(ticket);
        verify(tickets, never()).findForCheckIn(anyString());
    }

    @Test
    void invalidQrIsRejectedWithoutUpdatingTicket() {
        when(qr.verifyToken("bad")).thenThrow(new JwtException("invalid"));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.checkIn(new CheckInRequest(11L, null, null, "bad"), 7L));
        verifyNoInteractions(staffEvents);
        verify(tickets, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatusEnum.class, names = {"USED", "CANCELLED", "EXPIRED"})
    void invalidOrAlreadyUsedTicketsCannotBeCheckedIn(TicketStatusEnum status) {
        ticket.setStatus(status);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        verify(tickets, never()).save(any());
    }

    @Test
    void wrongEventOrShowAndPrematureCheckInAreRejected() {
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(new CheckInRequest(12L, 33L, "TICKET-1", null), 7L));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(new CheckInRequest(11L, 34L, "TICKET-1", null), 7L));
        ticket.getShow().setStartTime(Instant.now().plus(13, ChronoUnit.HOURS));
        ticket.getShow().setEndTime(Instant.now().plus(15, ChronoUnit.HOURS));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(new CheckInRequest(11L, null, "TICKET-1", null), 7L));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        verify(tickets, never()).save(any());
    }

    @Test
    void organizerMustOwnEventAndStaffMustBeAssigned() {
        Account outsider = new Account(); outsider.setAccountId(8L); outsider.setRole(RoleEnum.ORGANIZER);
        when(accounts.findById(8L)).thenReturn(Optional.of(outsider));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.checkIn(manual, 8L));
        Account staff = new Account(); staff.setAccountId(9L); staff.setRole(RoleEnum.STAFF);
        when(accounts.findById(9L)).thenReturn(Optional.of(staff));
        when(staffEvents.requireAssignedEvent(9L))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).thenReturn(event);
        assertStatus(HttpStatus.FORBIDDEN, () -> service.checkIn(manual, 9L));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.checkIn(new CheckInRequest(12L, 33L, "TICKET-1", null), 9L));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.checkIn(new CheckInRequest(11L, null, "TICKET-1", null), 9L));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(new CheckInRequest(11L, 34L, "TICKET-1", null), 9L));
        service.checkIn(manual, 9L);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 9L));
        verify(tickets).save(ticket);
    }

    @Test
    void staffMustSelectTheCorrectShowForQrAndCannotReuseTicketManually() {
        var staff = new Account();
        staff.setRole(RoleEnum.STAFF);
        when(accounts.findById(9L)).thenReturn(Optional.of(staff));
        when(staffEvents.requireAssignedEvent(9L)).thenReturn(event);
        var claims = mock(Claims.class);
        when(qr.verifyToken("token")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("TICKET-1");
        when(claims.get("qr_token_hash")).thenReturn("stored");
        when(tickets.findForCheckInByQrReference("TICKET-1", "stored")).thenReturn(Optional.of(ticket));
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.checkIn(new CheckInRequest(11L, null, null, "token"), 9L));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(new CheckInRequest(11L, 34L, null, "token"), 9L));
        service.checkIn(new CheckInRequest(11L, 33L, null, "token"), 9L);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 9L));
        verify(tickets).save(ticket);
    }

    @ParameterizedTest
    @EnumSource(value = ShowStatusEnum.class, names = {"CANCELLED","COMPLETED"})
    void closedShowsAndEventsCannotAdmitAnyone(ShowStatusEnum status) {
        ticket.getShow().setStatus(status);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        ticket.getShow().setStatus(ShowStatusEnum.SCHEDULED);
        event.setStatus(EventStatusEnum.CANCELLED);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        verify(tickets, never()).save(any());
    }

    @Test
    void expiredShowBlocksManualQrAndAllShowsBeforeSchedulerRuns() {
        ticket.getShow().setEndTime(Instant.now().minusSeconds(1));
        event.setEndDate(Instant.now().plusSeconds(3600));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(
                new CheckInRequest(11L, null, "TICKET-1", null), 7L));
        Account staff = new Account();
        staff.setRole(RoleEnum.STAFF);
        when(accounts.findById(9L)).thenReturn(Optional.of(staff));
        when(staffEvents.requireAssignedEvent(9L)).thenReturn(event);
        Claims claims = mock(Claims.class);
        when(qr.verifyToken("token")).thenReturn(claims);
        when(claims.getSubject()).thenReturn("TICKET-1");
        when(claims.get("qr_token_hash")).thenReturn("stored");
        when(tickets.findForCheckInByQrReference("TICKET-1", "stored")).thenReturn(Optional.of(ticket));
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(
                new CheckInRequest(11L, 33L, null, "token"), 9L));
        ticket.getShow().setEndTime(Instant.now().plusSeconds(60));
        event.setStatus(EventStatusEnum.COMPLETED);
        assertStatus(HttpStatus.CONFLICT, () -> service.checkIn(manual, 7L));
        verify(tickets, never()).save(any());
    }

    @Test
    void midnightShowOpensAtNoonOnPreviousDayAndClosesAtEnd() {
        Instant start = Instant.parse("2027-01-01T00:00:00+07:00");
        Instant open = Instant.parse("2026-12-31T12:00:00+07:00");
        Instant end = start.plusSeconds(3600);
        var status = ShowStatusEnum.SCHEDULED;
        assertEquals(open, EventCompletionRules.nextCheckInChange(status, start, end, open.minusNanos(1)));
        assertFalse(EventCompletionRules.canScanShow(status, start, end, open.minusNanos(1)));
        assertTrue(EventCompletionRules.canScanShow(status, start, end, open));
        assertEquals(end, EventCompletionRules.nextCheckInChange(status, start, end, open));
        assertTrue(EventCompletionRules.canScanShow(ShowStatusEnum.ONGOING, start, end, end.minusNanos(1)));
        assertFalse(EventCompletionRules.canScanShow(status, start, end, end));
        assertFalse(EventCompletionRules.canScanShow(status, null, end, open));
    }

    private static void assertStatus(HttpStatus expected, Runnable action) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
}
