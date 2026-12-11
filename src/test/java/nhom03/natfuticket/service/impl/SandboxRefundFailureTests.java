package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.SandboxTransferResult;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.SandboxGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

class SandboxRefundFailureTests {
  private final SandboxTransferRepository transfers = mock(SandboxTransferRepository.class);
  private final SandboxGateway gateway = mock(SandboxGateway.class);
  private final RefundRepository refunds = mock(RefundRepository.class);
  private final SePayConfig config = mock(SePayConfig.class);
  private final SePaySandboxServiceImpl service =
      new SePaySandboxServiceImpl(
          mock(BookingRepository.class), transfers, gateway, config, refunds);
  private SandboxTransfer transfer;

  @BeforeEach
  void setup() {
    var receipt = new PaymentReceipt();
    receipt.setBooking(PaymentTestFixtures.booking());
    var refund = new Refund();
    refund.setPaymentReceipt(receipt);
    refund.setStatus("SUCCEEDED");
    refund.setAmount(BigDecimal.valueOf(1000));
    when(refunds.findWithReceipt(5L)).thenReturn(Optional.of(refund));
    when(config.getBankAccountId()).thenReturn("merchant");
    when(config.getBuyerBankAccountId()).thenReturn("buyer");
    when(transfers.prepareTransfer(7L, 5L, "REFUND-5", "merchant", "buyer", refund.getAmount()))
        .thenReturn(9L);
    transfer = new SandboxTransfer();
    transfer.setBooking(receipt.getBooking());
    transfer.setRefund(refund);
    transfer.setOperationKey("REFUND-5");
    transfer.setAmount(refund.getAmount());
    transfer.setSourceBankAccountId("merchant");
    transfer.setDestinationBankAccountId("buyer");
    transfer.setDebitStatus("WAITING");
    transfer.setCreditStatus("WAITING");
    when(transfers.findTransfer(9L)).thenReturn(transfer);
    lenient().when(transfers.claimStep(anyLong(), anyBoolean())).thenReturn(1);
  }

  @Test
  void debitTimeoutNeverCreditsBuyerOrBlindlyRetries() {
    // Kiểm tra: trừ tiền bên nhận bị timeout thì không cộng người mua hay gửi lại mù.
    when(gateway.createOutgoingTransfer(any())).thenThrow(new ResourceAccessException("timeout"));
    assertEquals(
        503,
        assertThrows(ResponseStatusException.class, () -> service.completeRefundTransfer(5L))
            .getStatusCode()
            .value());
    verify(transfers).saveStepResult(eq(9L), eq(true), eq("UNKNOWN"), isNull(), anyString());
    verify(gateway, never()).createIncomingTransfer(any());
  }

  @Test
  void creditTimeoutDoesNotRepeatSuccessfulDebit() {
    // Kiểm tra: cộng người mua bị timeout giữ bước trừ thành công để không trừ lại.
    transfer.setDebitStatus("SUCCESS");
    when(gateway.createIncomingTransfer(any())).thenThrow(new ResourceAccessException("timeout"));
    assertThrows(ResponseStatusException.class, () -> service.completeRefundTransfer(5L));
    verify(gateway, never()).createOutgoingTransfer(any());
    verify(transfers).saveStepResult(eq(9L), eq(false), eq("UNKNOWN"), isNull(), anyString());
  }

  @ParameterizedTest
  @ValueSource(strings = {"UNKNOWN", "PROCESSING"})
  void ambiguousRefundCreditRequiresReviewWithoutSendingAgain(String state) {
    // Kiểm tra: bước cộng hoàn tiền chưa rõ kết quả không được tự chuyển thêm.
    transfer.setDebitStatus("SUCCESS");
    transfer.setCreditStatus(state);
    lenient().when(transfers.claimStep(9L, false)).thenReturn(0);
    assertEquals(
        409,
        assertThrows(ResponseStatusException.class, () -> service.completeRefundTransfer(5L))
            .getStatusCode()
            .value());
    verifyNoInteractions(gateway);
  }

  @Test
  void recoveredDebitContinuesCreditWithoutDebitingAgain() {
    // Kiểm tra: tra thấy bước trừ cũ thì chỉ thực hiện bước cộng còn thiếu.
    transfer.setDebitStatus("UNKNOWN");
    when(gateway.findTransfer(any())).thenReturn("existing-out");
    when(gateway.createIncomingTransfer(any())).thenReturn(new SandboxTransferResult("new-in"));
    service.completeRefundTransfer(5L);
    verify(gateway, never()).createOutgoingTransfer(any());
    verify(transfers).saveStepResult(9L, true, "SUCCESS", "existing-out", null);
    verify(transfers).saveStepResult(9L, false, "SUCCESS", "new-in", null);
  }

  @Test
  void unclaimedStepDoesNotContactGateway() {
    // Kiểm tra: bước đang được xử lý bởi request khác không gọi cổng lần nữa.
    when(transfers.claimStep(9L, true)).thenReturn(0);
    assertEquals(
        409,
        assertThrows(ResponseStatusException.class, () -> service.completeRefundTransfer(5L))
            .getStatusCode()
            .value());
    verifyNoInteractions(gateway);
  }
}
