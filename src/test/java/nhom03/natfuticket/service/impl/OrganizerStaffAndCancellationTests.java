package nhom03.natfuticket.service.impl;

import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.CreateStaffRequest;
import nhom03.natfuticket.dto.request.ResetStaffPasswordRequest;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.*;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.EventRefundService;
import nhom03.natfuticket.service.HomepageCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC 29–30, 34: staff lifecycle and cancellation authorization. */
@ExtendWith(MockitoExtension.class)
class OrganizerStaffAndCancellationTests {
    @Mock EventRepository events;
    @Mock PayoutRepository payouts;
    @Mock ShowRepository shows;
    @Mock AccountRepository accounts;
    @Mock UserRepository users;
    @Mock StaffAssignmentRepository assignments;
    @Mock PasswordEncoder encoder;
    @Mock EventRefundService refunds;
    @InjectMocks EventServiceImpl service;
    private Event event;

    @BeforeEach
    void owner() {
        User owner = new User(); owner.setUserId(7L);
        event = new Event(); event.setEventId(11L); event.setOrganizer(owner); event.setStatus(EventStatusEnum.PUBLISHED);
        lenient().when(events.findById(11L)).thenReturn(Optional.of(event));
    }

    @Test
    void createStaffNormalizesDetailsHashesPasswordAndAssignsOnlyToOwnedEvent() {
        when(encoder.encode("Password123")).thenReturn("hash");
        when(accounts.save(any(Account.class))).thenAnswer(call -> { Account a = call.getArgument(0); a.setAccountId(22L); return a; });
        when(users.save(any(User.class))).thenAnswer(call -> { User u = call.getArgument(0); u.setUserId(33L); return u; });
        var result = service.createStaff(11L, 7L, new CreateStaffRequest("  Nhân Viên  ", " Staff@Example.com ", "+84 912 345 678", "Password123"));
        var account = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(account.capture());
        assertEquals("staff@example.com", account.getValue().getEmail());
        assertEquals("hash", account.getValue().getPasswordHash());
        assertEquals(RoleEnum.STAFF, account.getValue().getRole());
        assertTrue(account.getValue().getIsActive());
        var staff = ArgumentCaptor.forClass(User.class);
        verify(users).save(staff.capture());
        assertEquals("Nhân Viên", staff.getValue().getFullName());
        assertEquals("0912345678", staff.getValue().getPhone());
        var assignment = ArgumentCaptor.forClass(StaffAssignment.class);
        verify(assignments).save(assignment.capture());
        assertSame(event, assignment.getValue().getEvent());
        assertSame(account.getValue(), assignment.getValue().getAccount());
        assertEquals(22L, result.accountId());
    }

    @Test
    void duplicateEmailAndForeignOrganizerCannotCreateStaff() {
        var request = new CreateStaffRequest("Nhân Viên", "a@example.com", "0912345678", "Password123");
        when(accounts.existsByEmailIgnoreCase("a@example.com")).thenReturn(true);
        assertStatus(HttpStatus.CONFLICT, () -> service.createStaff(11L, 7L, request));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.createStaff(11L, 8L, request));
        verify(accounts, never()).save(any());
        verifyNoInteractions(users, assignments, encoder);
    }

    @Test
    void deactivateRevokesSessionButDoesNotDeleteAccountOrAssignment() {
        Account staff = staff();
        when(assignments.findByEvent_EventIdAndAccount_AccountId(11L, 22L)).thenReturn(Optional.of(new StaffAssignment()));
        when(accounts.findById(22L)).thenReturn(Optional.of(staff));
        service.deactivateStaff(11L, 22L, 7L);
        assertFalse(staff.getIsActive());
        assertEquals(4L, staff.getSessionVersion());
        verify(accounts).save(staff);
        verify(accounts, never()).delete(any());
        verify(assignments, never()).delete(any());
    }

    @Test
    void staffMustBeAssignedAndResetRequiresMatchingPasswords() {
        var mismatch = new ResetStaffPasswordRequest("Password123", "Different123");
        assertStatus(HttpStatus.BAD_REQUEST, () -> service.resetStaffPassword(11L, 22L, 7L, mismatch));
        assertStatus(HttpStatus.NOT_FOUND, () -> service.deactivateStaff(11L, 22L, 7L));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.deactivateStaff(11L, 22L, 8L));
        verify(accounts, never()).save(any());
        verifyNoInteractions(encoder);
    }

    @Test
    void passwordResetHashesNewPasswordAndRevokesExistingSessions() {
        Account staff = staff();
        when(assignments.findByEvent_EventIdAndAccount_AccountId(11L, 22L)).thenReturn(Optional.of(new StaffAssignment()));
        when(accounts.findById(22L)).thenReturn(Optional.of(staff));
        when(encoder.encode("Password123")).thenReturn("new-hash");
        service.resetStaffPassword(11L, 22L, 7L, new ResetStaffPasswordRequest("Password123", "Password123"));
        assertEquals("new-hash", staff.getPasswordHash());
        assertEquals(4L, staff.getSessionVersion());
        verify(accounts).save(staff);
    }

    @Test
    void cancellationChangesEligibleShowsAndRequestsRefundsOnce() {
        var cache = mock(HomepageCacheService.class);
        service.setHomepageCache(cache);
        Show scheduled = show(ShowStatusEnum.SCHEDULED), completed = show(ShowStatusEnum.COMPLETED), cancelled = show(ShowStatusEnum.CANCELLED);
        when(shows.findAllByEventId(11L)).thenReturn(List.of(scheduled, completed, cancelled));
        when(refunds.requestRefundsForCancelledEvent(11L)).thenReturn(2);
        var result = service.cancelEvent(11L, new CancelEventRequest("  Thời tiết xấu  "), 7L);
        assertEquals(EventStatusEnum.CANCELLED, event.getStatus());
        assertEquals(ShowStatusEnum.CANCELLED, scheduled.getStatus());
        assertEquals(ShowStatusEnum.COMPLETED, completed.getStatus());
        assertEquals(1, result.cancelledShowsCount());
        assertEquals("Thời tiết xấu", result.reason());
        verify(shows).save(scheduled);
        verify(shows, never()).save(completed);
        verify(shows, never()).save(cancelled);
        verify(refunds).requestRefundsForCancelledEvent(11L);
        verify(cache).publicationChanged();
    }

    @Test
    void cancellationRejectsForeignOwnerAndTerminalStatesWithoutWrites() {
        assertStatus(HttpStatus.FORBIDDEN, () -> service.cancelEvent(11L, new CancelEventRequest("Lý do"), 8L));
        for (EventStatusEnum status : List.of(EventStatusEnum.CANCELLED, EventStatusEnum.COMPLETED)) {
            event.setStatus(status);
            assertStatus(HttpStatus.CONFLICT, () -> service.cancelEvent(11L, new CancelEventRequest("Lý do"), 7L));
        }
        verify(events, never()).save(any());
        verifyNoInteractions(shows, refunds);
    }

    private static Account staff() {
        Account a = new Account(); a.setRole(RoleEnum.STAFF); a.setIsActive(true); a.setSessionVersion(3L); return a;
    }
    private static Show show(ShowStatusEnum status) { Show show = new Show(); show.setStatus(status); return show; }
    private static void assertStatus(HttpStatus expected, Runnable action) {
        assertEquals(expected, assertThrows(ResponseStatusException.class, action::run).getStatusCode());
    }
}
