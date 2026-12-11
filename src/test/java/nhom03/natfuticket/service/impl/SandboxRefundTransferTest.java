package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.SandboxTransferResult;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.PaymentReceipt;
import nhom03.natfuticket.entity.Refund;
import nhom03.natfuticket.entity.SandboxTransfer;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.repository.SandboxTransferRepository;
import nhom03.natfuticket.service.SandboxGateway;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Optional;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SandboxRefundTransferTest {
    @Test
    void successfulRefundDebitsCompanyThenCreditsDemoBuyerAndSkipsCompletedSteps() {
        // Kiểm tra: trừ bên nhận, cộng lại người mua và bỏ qua bước hoàn đã xong.
        var bookings = mock(BookingRepository.class);
        var transfers = mock(SandboxTransferRepository.class);
        var gateway = mock(SandboxGateway.class);
        var config = mock(SePayConfig.class);
        var refunds = mock(RefundRepository.class);
        var service = new SePaySandboxServiceImpl(bookings, transfers, gateway, config, refunds);
        var booking = new Booking(); booking.setBookingId(5L); booking.setBookingCode("NATFU-123");
        var receipt = new PaymentReceipt(); receipt.setBooking(booking);
        var refund = new Refund(); refund.setStatus("SUCCEEDED"); refund.setPaymentReceipt(receipt); refund.setAmount(new BigDecimal("1000"));
        when(refunds.findWithReceipt(7L)).thenReturn(Optional.of(refund));
        when(config.getBankAccountId()).thenReturn("company");
        when(config.getBuyerBankAccountId()).thenReturn("buyer");
        when(transfers.prepareTransfer(5L, 7L, "REFUND-7", "company", "buyer", refund.getAmount())).thenReturn(9L);
        var transfer = new SandboxTransfer(); transfer.setBooking(booking); transfer.setRefund(refund);
        transfer.setOperationKey("REFUND-7"); transfer.setSourceBankAccountId("company");
        transfer.setDestinationBankAccountId("buyer"); transfer.setAmount(refund.getAmount());
        transfer.setDebitStatus("WAITING"); transfer.setCreditStatus("WAITING");
        when(transfers.findTransfer(9L)).thenReturn(transfer);
        when(transfers.claimStep(anyLong(), anyBoolean())).thenReturn(1);
        when(gateway.createOutgoingTransfer(any())).thenReturn(new SandboxTransferResult("out"));
        when(gateway.createIncomingTransfer(any())).thenReturn(new SandboxTransferResult("in"));
        service.completeRefundTransfer(7L);
        var order = inOrder(gateway);
        order.verify(gateway).createOutgoingTransfer(argThat(r -> r.bankAccountId().equals("company")));
        order.verify(gateway).createIncomingTransfer(argThat(r -> r.bankAccountId().equals("buyer")
                && r.content().equals("REFUND -NATFU-123")));
        transfer.setDebitStatus("SUCCESS"); transfer.setCreditStatus("SUCCESS");
        service.completeRefundTransfer(7L);
        verify(gateway, times(1)).createOutgoingTransfer(any());
        verify(gateway, times(1)).createIncomingTransfer(any());
    }

    @Test
    void pendingRefundDoesNotMoveMoney() {
        // Kiểm tra: không chuyển tiền khi yêu cầu hoàn còn chờ.
        var transfers = mock(SandboxTransferRepository.class);
        var gateway = mock(SandboxGateway.class);
        var refunds = mock(RefundRepository.class);
        var refund = new Refund(); refund.setStatus("PENDING");
        when(refunds.findWithReceipt(7L)).thenReturn(Optional.of(refund));
        new SePaySandboxServiceImpl(mock(BookingRepository.class), transfers, gateway, mock(SePayConfig.class), refunds).completeRefundTransfer(7L);
        verifyNoInteractions(transfers, gateway);
    }
}
