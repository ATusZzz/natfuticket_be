package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.EventPaymentInfoRequest;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.EventPaymentInfo;
import nhom03.natfuticket.entity.Payout;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.repository.EventPaymentInfoRepository;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.PayoutRepository;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.service.EventCompletionRules;
import nhom03.natfuticket.service.EventRefundService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrganizerPaymentInfoUnitTests {

    @Mock EventRepository eventRepository;
    @Mock ShowRepository showRepository;
    @Mock EventPaymentInfoRepository paymentInfoRepository;
    @Mock PayoutRepository payoutRepository;
    @Mock EventRefundService eventRefundService;
    @Mock JdbcTemplate jdbc;
    @Mock JavaMailSender mailSender;

    @InjectMocks EventServiceImpl eventService;

    private OrganizerPaymentInfoServiceImpl paymentInfoService;
    private Event event;

    @BeforeEach
    void setUp() {
        paymentInfoService = new OrganizerPaymentInfoServiceImpl(
                eventRepository, showRepository, paymentInfoRepository, payoutRepository, 48L);
        User owner = new User();
        owner.setUserId(2L);
        event = new Event();
        event.setEventId(21L);
        event.setOrganizer(owner);
        event.setTitle("Đêm nhạc mùa đông 2026");
        event.setStatus(EventStatusEnum.COMPLETED);
    }

    @Test
    void completionRulesHandleBoundaryAndStatusesAccurately() {
        Instant t = Instant.parse("2026-12-20T15:00:00Z");

        assertTrue(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.PUBLISHED, t, t));
        assertTrue(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.PUBLISHED, t, t.plusSeconds(1)));
        assertFalse(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.PUBLISHED, t, t.minusSeconds(1)));
        assertFalse(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.PUBLISHED, null, t));

        for (EventStatusEnum status : new EventStatusEnum[]{
                EventStatusEnum.DRAFT, EventStatusEnum.PENDING_REVIEW, EventStatusEnum.REJECTED, EventStatusEnum.CANCELLED}) {
            assertFalse(EventCompletionRules.hasEffectivelyEnded(status, t.minusSeconds(60), t));
        }
        assertFalse(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.COMPLETED, null, t));
        assertFalse(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.COMPLETED, t.plusSeconds(1), t));
        assertTrue(EventCompletionRules.hasEffectivelyEnded(EventStatusEnum.COMPLETED, t, t));

        assertFalse(EventCompletionRules.canCancel(EventStatusEnum.PUBLISHED, t, null, t));
        assertTrue(EventCompletionRules.canCancel(EventStatusEnum.PUBLISHED, t.plusSeconds(10), null, t));
        assertFalse(EventCompletionRules.canCancel(EventStatusEnum.COMPLETED, t, null, t));
        assertFalse(EventCompletionRules.canCancel(EventStatusEnum.CANCELLED, t, null, t));

        // Historical rejected payout on CANCELLED event must NOT grant edit permission.
        assertFalse(EventCompletionRules.canEditPaymentInfo(
                EventStatusEnum.CANCELLED, t.minusSeconds(60), PayoutStatusEnum.REJECTED, t));
        assertTrue(EventCompletionRules.canEditPaymentInfo(
                EventStatusEnum.COMPLETED, t, PayoutStatusEnum.REJECTED, t));
        assertFalse(EventCompletionRules.canEditPaymentInfo(
                EventStatusEnum.COMPLETED, t, PayoutStatusEnum.PENDING, t));
        assertFalse(EventCompletionRules.canEditPaymentInfo(
                EventStatusEnum.COMPLETED, t, PayoutStatusEnum.PROCESSING, t));
        assertFalse(EventCompletionRules.canEditPaymentInfo(
                EventStatusEnum.COMPLETED, t, PayoutStatusEnum.COMPLETED, t));
    }

    @Test
    void cancelEventRejectsPublishedEventThatHasEffectivelyEndedBeforeSchedulerRuns() {
        event.setStatus(EventStatusEnum.PUBLISHED);
        when(eventRepository.findById(21L)).thenReturn(Optional.of(event));
        when(showRepository.findLastActiveShowEndTime(21L)).thenReturn(Instant.now().minusSeconds(5));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> eventService.cancelEvent(21L, new CancelEventRequest("Hủy muộn"), 2L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(eventRepository, never()).save(any());
        verifyNoInteractions(eventRefundService);
    }

    @Test
    void organizerCannotAccessOrEditBeforeEventEndsOrForAnotherOrganizer() {
        event.setStatus(EventStatusEnum.PUBLISHED);
        when(eventRepository.findById(21L)).thenReturn(Optional.of(event));
        when(eventRepository.lockEventForUpdate(21L)).thenReturn(21L);
        when(showRepository.findLastActiveShowEndTime(21L)).thenReturn(Instant.now().plus(Duration.ofHours(2)));
        // Check the show boundary before looking up banking or payout records.

        ResponseStatusException getBeforeEnd = assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.getPaymentInfo(21L, 2L));
        assertEquals(HttpStatus.CONFLICT, getBeforeEnd.getStatusCode());

        var validReq = new EventPaymentInfoRequest("Vietcombank", "NGUYỄN VĂN A", "001234567890");
        ResponseStatusException putBeforeEnd = assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.upsertPaymentInfo(21L, validReq, 2L));
        assertEquals(HttpStatus.CONFLICT, putBeforeEnd.getStatusCode());

        ResponseStatusException foreignGet = assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.getPaymentInfo(21L, 99L));
        assertEquals(HttpStatus.FORBIDDEN, foreignGet.getStatusCode());

        ResponseStatusException foreignPut = assertThrows(
                ResponseStatusException.class,
                () -> paymentInfoService.upsertPaymentInfo(21L, validReq, 99L));
        assertEquals(HttpStatus.FORBIDDEN, foreignPut.getStatusCode());
    }

    @Test
    void upsertPreservesLeadingZerosBranchTaxCodeAndRejectedPayoutStatus() {
        Instant endedAt = Instant.now().minus(Duration.ofHours(2));
        Instant createdAt = Instant.now().minus(Duration.ofDays(1));
        EventPaymentInfo existing = new EventPaymentInfo();
        existing.setPaymentInfoId(50L);
        existing.setEvent(event);
        existing.setBankName("Old Bank");
        existing.setAccountHolderName("OLD NAME");
        existing.setAccountNumber("111111");
        existing.setBankBranch("Chi nhánh Sài Gòn");
        existing.setTaxCode("0101234567");
        existing.setCreatedAt(createdAt);

        Payout rejected = new Payout();
        rejected.setPayoutId(10L);
        rejected.setEvent(event);
        rejected.setPayoutCode("NATFUP21");
        rejected.setStatus(PayoutStatusEnum.REJECTED);
        rejected.setNetAmount(new BigDecimal("95000000"));
        rejected.setNotes("Ghi chú nội bộ của Admin");

        when(eventRepository.lockEventForUpdate(21L)).thenReturn(21L);
        when(eventRepository.findById(21L)).thenReturn(Optional.of(event));
        when(showRepository.findLastActiveShowEndTime(21L)).thenReturn(endedAt);
        when(paymentInfoRepository.lockByEventId(21L)).thenReturn(Optional.of(50L));
        when(payoutRepository.lockByEventId(21L)).thenReturn(Optional.of(rejected));
        when(paymentInfoRepository.findByEvent_EventId(21L)).thenReturn(Optional.of(existing));
        when(paymentInfoRepository.saveAndFlush(any(EventPaymentInfo.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = paymentInfoService.upsertPaymentInfo(
                21L,
                new EventPaymentInfoRequest("  Vietcombank  ", "  Nguyễn Văn Á  ", "001234567890"),
                2L);

        assertEquals("Vietcombank", existing.getBankName());
        assertEquals("Nguyễn Văn Á", existing.getAccountHolderName());
        assertEquals("001234567890", existing.getAccountNumber());
        assertEquals("Chi nhánh Sài Gòn", existing.getBankBranch());
        assertEquals("0101234567", existing.getTaxCode());
        assertEquals(createdAt, existing.getCreatedAt());
        assertEquals(PayoutStatusEnum.REJECTED, rejected.getStatus());
        assertTrue(response.editable());
        assertEquals("001234567890", response.paymentInfo().accountNumber());
        assertEquals("REJECTED", response.payout().status());
        assertEquals(new BigDecimal("95000000"), response.payout().netAmount());
        assertEquals(endedAt.plus(Duration.ofHours(48)), response.eligiblePayoutAt());
        verify(paymentInfoRepository).touchUpdatedAt(eq(50L), any(Instant.class));
    }

    @Test
    void upsertBlocksLockedPayoutStatuses() {
        Instant endedAt = Instant.now().minus(Duration.ofHours(60));
        when(eventRepository.lockEventForUpdate(21L)).thenReturn(21L);
        when(eventRepository.findById(21L)).thenReturn(Optional.of(event));
        when(showRepository.findLastActiveShowEndTime(21L)).thenReturn(endedAt);

        var req = new EventPaymentInfoRequest("Vietcombank", "NGUYEN VAN A", "001234567890");
        for (PayoutStatusEnum lockedStatus : new PayoutStatusEnum[]{
                PayoutStatusEnum.PENDING, PayoutStatusEnum.PROCESSING, PayoutStatusEnum.COMPLETED}) {
            Payout payout = new Payout();
            payout.setStatus(lockedStatus);
            when(payoutRepository.lockByEventId(21L)).thenReturn(Optional.of(payout));

            ResponseStatusException ex = assertThrows(
                    ResponseStatusException.class,
                    () -> paymentInfoService.upsertPaymentInfo(21L, req, 2L));
            assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        }
        verify(paymentInfoRepository, never()).saveAndFlush(any());
    }

    @Test
    void reminderEmailEscapesHtmlFormatsVietnamTimeAndBuildsCorrectUrl() throws Exception {
        var emailService = new PaymentInfoReminderEmailService(
                jdbc, paymentInfoRepository, mailSender,
                "noreply@natfu.test", "https://natfuticket.phucng.dev/",
                "Asia/Ho_Chi_Minh", 48L, true, 5, 300L, 300L);

        // 2026-12-20T15:00:00Z == 22:00 - 20/12/2026 in Asia/Ho_Chi_Minh (+07:00)
        Instant endedAt = Instant.parse("2026-12-20T15:00:00Z");
        var target = new PaymentInfoReminderEmailService.ReminderTarget(
                21L,
                "Đêm nhạc <script>alert(1)</script> & 2026",
                "COMPLETED",
                0,
                "BTC <b>NATFU</b>",
                "organizer1@natfu.test",
                "ORGANIZER",
                endedAt);

        var rendered = emailService.renderEmail(target, Instant.parse("2026-12-20T15:01:00Z"));
        assertEquals(
                "https://natfuticket.phucng.dev/tong-quan-btc?eventId=21&action=payment-info",
                rendered.paymentInfoUrl());
        assertEquals(
                "[NATFU Ticket] Bổ sung thông tin nhận tiền cho sự kiện \"Đêm nhạc <script>alert(1)</script> & 2026\"",
                rendered.subject());
        assertTrue(rendered.html().contains("22:00 - 20/12/2026"));
        assertTrue(rendered.html().contains("22:00 - 22/12/2026"));
        assertTrue(rendered.html().contains("48 giờ"));
        assertTrue(rendered.html().contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(rendered.html().contains("BTC &lt;b&gt;NATFU&lt;/b&gt;"));
        assertFalse(rendered.html().contains("<script>alert(1)</script>"));
        assertTrue(rendered.html().contains("href=\"https://natfuticket.phucng.dev/tong-quan-btc?eventId=21&amp;action=payment-info\""));
        assertTrue(rendered.plainText().contains("22:00 - 20/12/2026"));
        assertTrue(rendered.plainText().contains("22:00 - 22/12/2026"));
        assertTrue(rendered.plainText().contains("https://natfuticket.phucng.dev/tong-quan-btc?eventId=21&action=payment-info"));
    }
}
