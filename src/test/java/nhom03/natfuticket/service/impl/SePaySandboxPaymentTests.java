package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.SandboxTransferResult;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.SandboxTransfer;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.SandboxGateway;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

class SePaySandboxPaymentTests {
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final SandboxTransferRepository transfers = mock(SandboxTransferRepository.class);
    private final SandboxGateway gateway = mock(SandboxGateway.class);
    private final SePayConfig config = mock(SePayConfig.class);
    private final SePaySandboxServiceImpl service =
            new SePaySandboxServiceImpl(
                    bookings, transfers, gateway, config, mock(RefundRepository.class));
    private Booking booking;
    private SandboxTransfer transfer;

    @BeforeEach
    void setup() {
        booking = PaymentTestFixtures.booking();
        transfer = new SandboxTransfer();
        transfer.setBooking(booking);
        transfer.setOperationKey("PAY-" + booking.getBookingCode());
        transfer.setSourceBankAccountId("buyer");
        transfer.setDestinationBankAccountId("merchant");
        transfer.setAmount(booking.getTotalAmount());
        transfer.setDebitStatus("WAITING");
        transfer.setCreditStatus("WAITING");
        when(bookings.findOwnedBooking(4L, booking.getBookingCode()))
                .thenReturn(Optional.of(booking));
        when(config.getBuyerBankAccountId()).thenReturn("buyer");
        when(config.getBankAccountId()).thenReturn("merchant");
        when(config.getPaymentCodePrefix()).thenReturn("NATFU");
        when(transfers.prepareTransfer(
                        eq(7L), isNull(), anyString(), eq("buyer"), eq("merchant"), any()))
                .thenReturn(9L);
        when(transfers.findTransfer(9L)).thenReturn(transfer);
        when(transfers.claimStep(anyLong(), anyBoolean())).thenReturn(1);
        when(gateway.createOutgoingTransfer(any())).thenReturn(new SandboxTransferResult("out-1"));
        when(gateway.createIncomingTransfer(any())).thenReturn(new SandboxTransferResult("in-1"));
        doAnswer(
                        i -> {
                            if (i.getArgument(1, Boolean.class))
                                transfer.setDebitStatus(i.getArgument(2));
                            else transfer.setCreditStatus(i.getArgument(2));
                            return null;
                        })
                .when(transfers)
                .saveStepResult(
                        anyLong(),
                        anyBoolean(),
                        anyString(),
                        nullable(String.class),
                        nullable(String.class));
    }

    private void pay() {
        service.pay(4L, booking.getBookingCode());
    }

    @Test
    void debitsBuyerBeforeCreditingMerchantAndWaitsForWebhook() {
        // Kiểm tra: trừ người mua trước, cộng bên nhận sau và chờ webhook xác nhận.
        var response = service.pay(4L, booking.getBookingCode());
        var order = inOrder(gateway);
        order.verify(gateway)
                .createOutgoingTransfer(
                        argThat(
                                r ->
                                        r.bankAccountId().equals("buyer")
                                                && r.direction().equals("out")
                                                && r.amount().compareTo(booking.getTotalAmount())
                                                        == 0));
        order.verify(gateway)
                .createIncomingTransfer(
                        argThat(
                                r ->
                                        r.bankAccountId().equals("merchant")
                                                && r.direction().equals("in")
                                                && r.content()
                                                        .startsWith(
                                                                booking.getPaymentCode() + " ")));
        assertEquals(BookingStatusEnum.PENDING, booking.getStatus());
        assertEquals("SUCCESS", transfer.getDebitStatus());
        assertEquals("SUCCESS", transfer.getCreditStatus());
        assertEquals("WAITING_CONFIRMATION", response.status());
        pay();
        verify(gateway, times(1)).createOutgoingTransfer(any());
        verify(gateway, times(1)).createIncomingTransfer(any());
    }

    @Test
    void missingOwnedBookingCannotMoveFunds() {
        // Kiểm tra: không chuyển tiền cho đơn không thuộc người mua.
        assertThrows(ResponseStatusException.class, () -> service.pay(99L, "other"));
        verifyNoInteractions(gateway, transfers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FREE", "BELOW_MINIMUM", "EXPIRED", "CANCELLED"})
    void ineligibleOrderCannotMoveFunds(String state) {
        // Kiểm tra: chặn chuyển tiền cho đơn miễn phí, dưới mức tối thiểu hoặc hết hạn.
        switch (state) {
            case "FREE" -> booking.setTotalAmount(BigDecimal.ZERO);
            case "BELOW_MINIMUM" -> booking.setTotalAmount(BigDecimal.valueOf(999));
            case "EXPIRED" -> booking.setExpiresAt(Instant.now().minusSeconds(1));
            default -> booking.setStatus(BookingStatusEnum.CANCELLED);
        }
        assertEquals(
                409,
                assertThrows(ResponseStatusException.class, this::pay).getStatusCode().value());
        verifyNoInteractions(gateway, transfers);
    }

    @Test
    void assignsCodeBeforeFirstPayment() {
        // Kiểm tra: gán mã trước lần thanh toán đầu.
        booking.setPaymentCode(null);
        pay();
        verify(bookings).assignPaymentCode(7L, "NATFU000000000007");
    }

    @Test
    void timeoutOnDebitRecordsUnknownAndNeverCreditsMerchant() {
        // Kiểm tra: ghi trạng thái chưa rõ khi trừ tiền timeout và chưa cộng bên nhận.
        when(gateway.createOutgoingTransfer(any())).thenThrow(new IllegalStateException("timeout"));
        assertEquals(
                503,
                assertThrows(ResponseStatusException.class, this::pay).getStatusCode().value());
        assertEquals("UNKNOWN", transfer.getDebitStatus());
        verify(gateway, never()).createIncomingTransfer(any());
    }

    @Test
    void unknownDebitWithoutReconciliationResultIsNotSentAgain() {
        // Kiểm tra: không trừ lại khi chưa đối soát được bước tiền ra.
        transfer.setDebitStatus("UNKNOWN");
        assertEquals(
                409,
                assertThrows(ResponseStatusException.class, this::pay).getStatusCode().value());
        verify(gateway).findTransfer(argThat(r -> r.bankAccountId().equals("buyer")));
        verify(gateway, never()).createOutgoingTransfer(any());
        verify(gateway, never()).createIncomingTransfer(any());
    }

    @Test
    void unknownDebitFoundByReferenceContinuesWithMerchantCredit() {
        // Kiểm tra: tiếp tục cộng bên nhận khi đã tìm thấy bước trừ trước đó.
        transfer.setDebitStatus("UNKNOWN");
        when(gateway.findTransfer(any())).thenReturn("existing-out");
        pay();
        verify(gateway, never()).createOutgoingTransfer(any());
        verify(gateway).createIncomingTransfer(any());
    }

    @Test
    void creditTimeoutDoesNotDebitBuyerAgainOnRecheck() {
        // Kiểm tra: không trừ người mua lần nữa khi đối soát timeout bước cộng.
        when(gateway.createIncomingTransfer(any())).thenThrow(new IllegalStateException("timeout"));
        assertThrows(ResponseStatusException.class, this::pay);
        assertEquals("UNKNOWN", transfer.getCreditStatus());
        when(gateway.findTransfer(any())).thenReturn("existing-credit");
        pay();
        verify(gateway, times(1)).createOutgoingTransfer(any());
        verify(gateway, times(1)).createIncomingTransfer(any());
        assertEquals("SUCCESS", transfer.getCreditStatus());
    }

    @Test
    void claimedStepRejectsConcurrentRequestBeforeCallingGateway() {
        // Kiểm tra: chặn yêu cầu đồng thời khi bước chuyển tiền đã được nhận xử lý.
        when(transfers.claimStep(9L, true)).thenReturn(0);
        assertEquals(
                409,
                assertThrows(ResponseStatusException.class, this::pay).getStatusCode().value());
        verifyNoInteractions(gateway);
    }
}
