package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.dto.RefundCommand;
import nhom03.natfuticket.dto.RefundResult;
import nhom03.natfuticket.entity.PaymentReceipt;
import nhom03.natfuticket.entity.Refund;
import nhom03.natfuticket.repository.RefundRepository;
import nhom03.natfuticket.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

class RefundServiceTests {
  private final RefundRepository repository = mock(RefundRepository.class);
  private final PaymentGateway gateway = mock(PaymentGateway.class);
  private final RefundCompletionService completion = mock(RefundCompletionService.class);
  private final SePaySandboxService sandbox = mock(SePaySandboxService.class);
  private final RefundServiceImpl service =
      new RefundServiceImpl(
          repository, new PaymentGatewaySelector(List.of(gateway)), completion, sandbox);
  private Refund refund;

  @BeforeEach
  void setup() {
    PaymentReceipt receipt = new PaymentReceipt();
    receipt.setReceiptId(12L);
    receipt.setProvider("SEPAY");
    receipt.setBankReference("SB-TEST");
    receipt.setAmount(new BigDecimal("105000"));
    refund = new Refund();
    refund.setRefundId(5L);
    refund.setPaymentReceipt(receipt);
    refund.setAmount(receipt.getAmount());
    refund.setAttemptCount(1);
    refund.setIdempotencyKey("refund-stable-key");
    lenient().when(gateway.provider()).thenReturn("SEPAY");
    lenient().when(repository.findWithReceipt(5L)).thenReturn(Optional.of(refund));
    lenient().when(repository.prepareAttempt(5L)).thenReturn(1);
    lenient().when(gateway.findTransaction("SB-TEST")).thenReturn("TX-ORIGINAL");
  }

  @Test
  void existingBusinessKeyReturnsExistingRefundWithoutInsert() {
    // Kiểm tra: cùng biên nhận không tạo thêm yêu cầu hoàn tiền.
    when(repository.findByBusinessKey("refund-receipt-12")).thenReturn(Optional.of(refund));
    assertEquals(5L, service.requestRefund(refund.getPaymentReceipt(), "DUPLICATE_PAYMENT"));
    verify(repository, never()).save(any());
  }

  @Test
  void newRefundPersistsFullAmountReasonAndStableKey() {
    // Kiểm tra: lưu đủ số tiền, lý do và khóa chống hoàn trùng.
    when(repository.findByBusinessKey(anyString())).thenReturn(Optional.empty());
    when(repository.save(any()))
        .thenAnswer(
            i -> {
              Refund saved = i.getArgument(0);
              assertEquals("WAITING", saved.getStatus());
              assertEquals(0, saved.getAttemptCount());
              assertEquals("refund-receipt-12", saved.getBusinessKey());
              assertEquals(new BigDecimal("105000"), saved.getAmount());
              assertEquals("PAID_AFTER_EXPIRY", saved.getReason());
              assertTrue(saved.getIdempotencyKey().startsWith("refund-"));
              assertNotNull(saved.getCreatedAt());
              saved.setRefundId(5L);
              return saved;
            });
    assertEquals(5L, service.requestRefund(refund.getPaymentReceipt(), "PAID_AFTER_EXPIRY"));
  }

  @ParameterizedTest
  @CsvSource({
    "succeeded,SUCCEEDED",
    "pending,PENDING",
    "failed,FAILED",
    "rejected,FAILED",
    "unknown,NEEDS_REVIEW"
  })
  void gatewayStatusesAreMappedAndOnlySuccessCompletesTransfer(String remote, String local) {
    // Kiểm tra: chỉ hoàn thành chuyển tiền khi cổng xác nhận thành công.
    when(gateway.refund(any())).thenReturn(new RefundResult("RF-TEST", remote));
    service.executeRefund(5L);
    verify(repository).applyGatewayResult(5L, local, "RF-TEST", null);
    verify(gateway)
        .refund(new RefundCommand("TX-ORIGINAL", new BigDecimal("105000"), "refund-stable-key"));
    if (remote.equals("succeeded")) {
      verify(completion).completeSuccessfulRefund(5L);
      verify(sandbox).completeRefundTransfer(5L);
    } else verifyNoInteractions(completion, sandbox);
  }

  @Test
  void unclaimedAttemptNeverCallsGateway() {
    // Kiểm tra: không gọi cổng khi DB từ chối quyền xử lý hoặc hết lượt thử.
    when(repository.prepareAttempt(5L)).thenReturn(0);
    service.executeRefund(5L);
    verify(repository, never()).findWithReceipt(anyLong());
    verify(gateway, never()).refund(any());
    verifyNoInteractions(completion, sandbox);
  }

  @Test
  void knownGatewayIdQueriesStatusInsteadOfCreatingAnotherRefund() {
    // Kiểm tra: đã có mã hoàn tiền thì chỉ tra cứu lại kết quả.
    refund.setGatewayRefundId("RF-EXISTING");
    when(gateway.getRefund("RF-EXISTING")).thenReturn(new RefundResult("RF-EXISTING", "pending"));
    service.executeRefund(5L);
    verify(gateway, never()).refund(any());
    verify(gateway, never()).findTransaction(anyString());
    verify(repository).applyGatewayResult(5L, "PENDING", "RF-EXISTING", null);
  }

  @ParameterizedTest
  @CsvSource({"1,WAITING", "3,NEEDS_REVIEW"})
  void rateLimitStopsAutomaticallyAfterThirdAttempt(int attempts, String expected) {
    // Kiểm tra: giới hạn request chỉ cho phép thử lại trong số lượt đã duyệt.
    refund.setAttemptCount(attempts);
    when(gateway.findTransaction(anyString()))
        .thenThrow(
            HttpClientErrorException.create(
                HttpStatus.TOO_MANY_REQUESTS, "rate limit", HttpHeaders.EMPTY, new byte[0], null));
    service.executeRefund(5L);
    verify(repository).applyGatewayResult(eq(5L), eq(expected), isNull(), contains("429"));
    verifyNoInteractions(completion, sandbox);
  }

  @ParameterizedTest
  @CsvSource({"400,FAILED", "403,FAILED", "500,NEEDS_REVIEW", "503,NEEDS_REVIEW"})
  void httpFailuresDoNotBecomeSuccessfulRefunds(int status, String expected) {
    // Kiểm tra: phân biệt cổng từ chối với lỗi máy chủ chưa rõ kết quả.
    RuntimeException error =
        status < 500
            ? HttpClientErrorException.create(
                HttpStatus.valueOf(status), "test", HttpHeaders.EMPTY, new byte[0], null)
            : HttpServerErrorException.create(
                HttpStatus.valueOf(status), "test", HttpHeaders.EMPTY, new byte[0], null);
    when(gateway.findTransaction(anyString())).thenThrow(error);
    service.executeRefund(5L);
    verify(repository)
        .applyGatewayResult(eq(5L), eq(expected), isNull(), contains("HTTP " + status));
    verifyNoInteractions(completion, sandbox);
  }

  @Test
  void timeoutIsRecordedForReviewAndRetryUsesSameKey() {
    // Kiểm tra: timeout giữ trạng thái cần kiểm tra và thử lại bằng khóa cũ.
    when(gateway.refund(any()))
        .thenThrow(new ResourceAccessException("timeout"))
        .thenReturn(new RefundResult("RF-RETRY", "pending"));
    service.executeRefund(5L);
    verify(repository).applyGatewayResult(eq(5L), eq("NEEDS_REVIEW"), isNull(), anyString());
    service.retryRefund(5L);
    verify(gateway, times(2))
        .refund(new RefundCommand("TX-ORIGINAL", refund.getAmount(), "refund-stable-key"));
    verifyNoInteractions(completion, sandbox);
  }

  @Test
  void checkWithoutGatewayIdDoesNotGuessSuccess() {
    // Kiểm tra: không tự kết luận thành công khi chưa có mã tra cứu.
    refund.setStatus("NEEDS_REVIEW");
    service.checkRefund(5L);
    verify(gateway, never()).getRefund(any());
    verifyNoInteractions(completion, sandbox);
  }

  @Test
  void checkPendingQueriesGatewayAndCompletesConfirmedSuccess() {
    // Kiểm tra: đối soát khoản chờ bằng mã hoàn tiền đã lưu.
    refund.setStatus("PENDING");
    refund.setGatewayRefundId("RF-CHECK");
    when(gateway.getRefund("RF-CHECK")).thenReturn(new RefundResult("RF-CHECK", "succeeded"));
    service.checkRefund(5L);
    verify(completion).completeSuccessfulRefund(5L);
    verify(sandbox).completeRefundTransfer(5L);
  }

  @Test
  void successfulRefundRechecksOnlyLocalCompletionAndSandboxFailureIsContained() {
    // Kiểm tra: lỗi bước mô phỏng không đổi kết quả hoàn tiền đã xác nhận.
    refund.setStatus("SUCCEEDED");
    doThrow(new IllegalStateException("sandbox timeout")).when(sandbox).completeRefundTransfer(5L);
    assertDoesNotThrow(() -> service.checkRefund(5L));
    verify(completion).completeSuccessfulRefund(5L);
    verify(gateway, never()).getRefund(any());
    verify(repository, never()).applyGatewayResult(anyLong(), anyString(), any(), any());
  }

  @Test
  void selectorRejectsUnsupportedPaymentMethod() {
    // Kiểm tra: phương thức chưa hỗ trợ trả lỗi rõ ràng trước khi gọi cổng.
    ResponseStatusException error =
        assertThrows(
            ResponseStatusException.class,
            () -> new PaymentGatewaySelector(List.of(gateway)).select("UNKNOWN"));
    assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
  }
}
