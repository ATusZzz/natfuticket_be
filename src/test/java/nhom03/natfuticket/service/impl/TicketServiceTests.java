package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.request.TicketSearchRequest;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.*;
import nhom03.natfuticket.repository.TicketRepository;
import nhom03.natfuticket.service.TicketQrService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

class TicketServiceTests {
    private final TicketRepository repository = mock(TicketRepository.class);
    private final TicketQrService qr = mock(TicketQrService.class);
    private final TicketServiceImpl service = new TicketServiceImpl(repository, qr);

    @Test
    void issuesOneUniqueTicketPerQuantityWithSharedBuyerInformation() {
        // Kiểm tra: cấp đủ vé với mã riêng và dùng chung thông tin người mua.
        Booking b = PaymentTestFixtures.booking();
        when(qr.createReferenceHash()).thenReturn("a".repeat(64), "b".repeat(64));
        service.issueTickets(b);
        var saved = ArgumentCaptor.forClass(Ticket.class);
        verify(repository, times(2)).save(saved.capture());
        List<Ticket> tickets = saved.getAllValues();
        assertNotEquals(tickets.get(0).getTicketCode(), tickets.get(1).getTicketCode());
        assertNotEquals(tickets.get(0).getQrTokenHash(), tickets.get(1).getQrTokenHash());
        assertEquals(List.of(1, 2), tickets.stream().map(Ticket::getIssuedIndex).toList());
        for (Ticket t : tickets) {
            assertEquals(b.getContactName(), t.getHolderName());
            assertEquals(b.getContactEmail(), t.getHolderEmail());
            assertEquals(b.getContactPhone(), t.getHolderPhone());
            assertEquals(TicketStatusEnum.VALID, t.getStatus());
            assertSame(b.getDetails().getFirst(), t.getBookingDetail());
            assertSame(b.getDetails().getFirst().getTicketType().getShow(), t.getShow());
            assertTrue(t.getTicketCode().matches("NFT[A-F0-9]{32}"));
            assertNull(t.getQrCodeUrl());
        }
    }

    @Test
    void existingTicketsPreventReissuance() {
        // Kiểm tra: chặn cấp lại khi đơn đã có vé.
        when(repository.countIssued(11L)).thenReturn(2L);
        assertThrows(
                IllegalStateException.class,
                () -> service.issueTickets(PaymentTestFixtures.booking()));
        verify(repository, never()).save(any());
        verifyNoInteractions(qr);
    }

    @Test
    void emptyTicketPageUsesFourItemsAndZeroCounts() {
        // Kiểm tra: trả trang rỗng mặc định bốn vé và bộ đếm bằng không.
        when(repository.findMyTicketRows(anyLong(), any(), any(), any())).thenReturn(List.of());
        when(repository.countMyTicketsByStatus(4L)).thenReturn(List.of());
        var page = service.getMyTickets(4L, new TicketSearchRequest(null, null, null, null));
        assertEquals(4, page.size());
        assertFalse(page.hasMore());
        assertEquals(0, page.total());
        assertEquals(
                Map.of("VALID", 0L, "USED", 0L, "EXPIRED", 0L, "CANCELLED", 0L),
                page.statusCounts());
        verify(repository).findMyTicketRows(4L, "ALL", "", PageRequest.of(0, 4));
    }

    @Test
    void searchAndPaginationStayScopedToOwner() {
        // Kiểm tra: tìm và phân trang vé theo đúng người mua.
        when(repository.countMyTickets(4L, "VALID", "NATFU")).thenReturn(10L);
        when(repository.findMyTicketRows(anyLong(), any(), any(), any()))
                .thenReturn(List.of(PaymentTestFixtures.ticket()));
        when(repository.countMyTicketsByStatus(4L)).thenReturn(List.of());
        var page = service.getMyTickets(4L, new TicketSearchRequest("VALID", " NATFU ", 1, 4));
        assertTrue(page.hasMore());
        assertEquals("NFT-TEST", page.items().getFirst().ticketCode());
        verify(repository).findMyTicketRows(4L, "VALID", "NATFU", PageRequest.of(1, 4));
    }

    @Test
    void missingOrOtherOwnersTicketReturns404WithoutQr() {
        // Kiểm tra: không trả vé hoặc QR của người khác.
        when(repository.findMyTicketDetail(4L, "missing")).thenReturn(Optional.empty());
        assertEquals(
                404,
                assertThrows(ResponseStatusException.class, () -> service.getQr(4L, "missing"))
                        .getStatusCode()
                        .value());
        assertThrows(ResponseStatusException.class, () -> service.getMyTicket(4L, "missing"));
        verifyNoInteractions(qr);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "USED",
                "CANCELLED",
                "EXPIRED",
                "EVENT_CANCELLED",
                "SHOW_CANCELLED",
                "SHOW_COMPLETED",
                "SHOW_ENDED"
            })
    void unusableTicketCannotGenerateQr(String state) {
        // Kiểm tra: không cấp QR cho vé đã dùng, hủy hoặc hết hạn.
        Ticket t = PaymentTestFixtures.ticket();
        switch (state) {
            case "EVENT_CANCELLED" -> t.getShow().getEvent().setStatus(EventStatusEnum.CANCELLED);
            case "SHOW_CANCELLED" -> t.getShow().setStatus(ShowStatusEnum.CANCELLED);
            case "SHOW_COMPLETED" -> t.getShow().setStatus(ShowStatusEnum.COMPLETED);
            case "SHOW_ENDED" -> t.getShow().setEndTime(Instant.now().minusSeconds(1));
            default -> t.setStatus(TicketStatusEnum.valueOf(state));
        }
        when(repository.findMyTicketDetail(4L, t.getTicketCode())).thenReturn(Optional.of(t));
        assertEquals(
                409,
                assertThrows(
                                ResponseStatusException.class,
                                () -> service.getQr(4L, t.getTicketCode()))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(qr);
        assertNotEquals("VALID", service.getMyTicket(4L, t.getTicketCode()).ticket().status());
    }

    @Test
    void validTicketReturnsSignedQrWithExpiryAndDetail() {
        // Kiểm tra: trả QR có chữ ký, hạn dùng và chi tiết vé hợp lệ.
        Ticket t = PaymentTestFixtures.ticket();
        var realQr = new TicketQrServiceImpl(Base64.getEncoder().encodeToString(new byte[32]));
        when(repository.findMyTicketDetail(4L, t.getTicketCode())).thenReturn(Optional.of(t));
        when(qr.createToken(t)).thenReturn(realQr.createToken(t));
        when(qr.verifyToken(anyString())).thenAnswer(i -> realQr.verifyToken(i.getArgument(0)));
        var response = service.getQr(4L, t.getTicketCode());
        assertTrue(response.expiresAt().isAfter(response.serverTime()));
        assertEquals(t.getTicketCode(), realQr.verifyToken(response.token()).getSubject());
        var detail = service.getMyTicket(4L, t.getTicketCode());
        assertEquals("NATFU-TEST", detail.bookingCode());
    }
}
