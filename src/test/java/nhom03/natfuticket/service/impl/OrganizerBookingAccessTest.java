package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.OrganizerBookingRepository;
import nhom03.natfuticket.repository.OrganizerBookingRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrganizerBookingAccessTest {
    @Mock EventRepository events;
    @Mock OrganizerBookingRepository bookings;
    @InjectMocks EventServiceImpl service;

    private Event ownedEvent() {
        var owner = new User(); owner.setUserId(8L);
        var event = new Event(); event.setOrganizer(owner);
        return event;
    }

    @Test
    void anotherOrganizerCannotReadBookingDetails() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        var error = assertThrows(ResponseStatusException.class, () -> service.getEventBookingDetail(1L, 9L, 11L));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(bookings);
    }

    @Test
    void bookingMustBelongToRequestedEvent() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        when(bookings.containsBooking(1L, 11L)).thenReturn(false);
        var error = assertThrows(ResponseStatusException.class, () -> service.getEventBookingDetail(1L, 8L, 11L));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(bookings, never()).findIssuedTickets(anyLong(), anyLong());
        verify(bookings, never()).findRefunds(anyLong());
    }

    @Test
    void bookingListIncludesQuantitiesForEachTicketType() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        var row = mock(OrganizerBookingRow.class);
        when(row.getBookingId()).thenReturn(11L);
        when(bookings.search(eq(1L), eq(""), isNull(), isNull(), any())).thenReturn(new PageImpl<>(List.of(row)));
        var vip = mock(OrganizerBookingRepository.TicketLine.class);
        when(vip.getBookingId()).thenReturn(11L); when(vip.getTicketTypeId()).thenReturn(2L); when(vip.getName()).thenReturn("VIP"); when(vip.getQuantity()).thenReturn(2);
        var ga = mock(OrganizerBookingRepository.TicketLine.class);
        when(ga.getBookingId()).thenReturn(11L); when(ga.getTicketTypeId()).thenReturn(3L); when(ga.getName()).thenReturn("GA"); when(ga.getQuantity()).thenReturn(1);
        when(bookings.findTicketLines(1L, List.of(11L))).thenReturn(List.of(vip, ga));
        var result = service.getEventBookings(1L, 8L, "", null, null, 0, 10);
        assertEquals(2, result.items().getFirst().ticketLines().size());
        assertEquals(2, result.items().getFirst().ticketLines().getFirst().quantity());
    }

    @Test
    void listForwardsTrimmedKeywordFilterAndPaginationWithoutFetchingEmptyTicketLines() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        when(bookings.search(1L, "alice", "CONFIRMED", 3L, PageRequest.of(1, 10)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(1, 10), 0));
        var result = service.getEventBookings(1L, 8L, "  alice  ", "CONFIRMED", 3L, 1, 10);
        assertTrue(result.items().isEmpty());
        verify(bookings).search(1L, "alice", "CONFIRMED", 3L, PageRequest.of(1, 10));
        verify(bookings, never()).findTicketLines(anyLong(), anyList());
    }

    @Test
    void invalidPaginationIsRejectedBeforeQueryingBookings() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        for (int[] pagination : List.of(new int[]{-1, 10}, new int[]{0, 0}, new int[]{0, 101})) {
            var error = assertThrows(ResponseStatusException.class,
                    () -> service.getEventBookings(1L, 8L, null, null, null, pagination[0], pagination[1]));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        }
        verifyNoInteractions(bookings);
    }

    @Test
    void foreignOrganizerCannotListBookings() {
        when(events.findById(1L)).thenReturn(Optional.of(ownedEvent()));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.getEventBookings(1L, 9L, null, null, null, 0, 10));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(bookings);
    }
}
