package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.concurrent.*;
import nhom03.natfuticket.dto.request.*;
import nhom03.natfuticket.repository.*;
import org.junit.jupiter.api.*;

class PaymentRollbackDatabaseTests extends PaymentDatabaseFixture {
  @Test
  void failureAfterRealTicketInsertRollsBackReceiptPaymentTicketsAndStock() {
    // Kiểm tra: rollback biên nhận, thanh toán, vé và tồn kho sau lỗi cấp vé thật.
    failAfterIssuance(false);
    assertThrows(ForcedPaymentFailure.class, () -> confirmation.confirmPayment(notification()));
    assertTrue(observedWrites.get(), "Phải có ghi DB thật trước khi gây lỗi");
    assertRolledBack();
  }

  @Test
  void commitFailureRollsBackEvenAfterOrderHasBeenMarkedConfirmed() {
    // Kiểm tra: rollback dù đơn đã được đánh dấu xác nhận trước commit.
    failAfterIssuance(true);
    assertThrows(ForcedPaymentFailure.class, () -> confirmation.confirmPayment(notification()));
    assertTrue(observedWrites.get(), "Phải quan sát trạng thái CONFIRMED trước khi rollback");
    assertRolledBack();
  }

  @Test
  void failedWebhookCanRetryAndSuccessfulWebhookDoesNotIssueAgain() {
    // Kiểm tra: thử lại webhook sau rollback và không cấp vé trùng sau thành công.
    failAfterIssuance(false);
    assertThrows(ForcedPaymentFailure.class, () -> confirmation.confirmPayment(notification()));
    assertRolledBack();
    doCallRealMethod().when(ticketTarget).issueTickets(any());
    assertTrue(confirmation.confirmPayment(notification()).newTicketsIssued());
    assertCommitted();
    assertFalse(confirmation.confirmPayment(notification()).newTicketsIssued());
    assertCommitted();
    verify(email, times(1)).sendPaymentConfirmationAsync(bookingId);
  }

  @Test
  void successfulPaymentCommitsRealRowsAndTriggersEmailAfterCommit() {
    // Kiểm tra: commit dữ liệu thật và gọi email sau khi thanh toán thành công.
    assertTrue(confirmation.confirmPayment(notification()).newTicketsIssued());
    assertCommitted();
    verify(email).sendPaymentConfirmationAsync(bookingId);
    verifyNoInteractions(refunds);
  }
}
