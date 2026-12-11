package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.*;
import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.request.*;
import nhom03.natfuticket.repository.*;
import org.junit.jupiter.api.*;

class PaymentWorkflowDatabaseTests extends PaymentDatabaseFixture {
  @Test
  void parallelIdenticalWebhooksCommitOnePaymentAndOneTicketSet() throws Exception {
    // Kiểm tra: webhook trùng đồng thời chỉ ghi một thanh toán và một bộ vé.
    var results = parallel(6, n -> confirmation.confirmPayment(notification()));
    assertEquals(1, results.stream().filter(n -> n.newTicketsIssued()).count());
    assertCommitted();
    verify(email, times(1)).sendPaymentConfirmationAsync(bookingId);
  }

  @Test
  void parallelDifferentPaymentsIssueOnceAndFlagTheOtherForRefund() throws Exception {
    // Kiểm tra: hai khoản trả cùng đơn chỉ một khoản được dùng phát vé.
    var results = parallel(2, n -> confirmation.confirmPayment(notification("-" + n)));
    assertEquals(1, results.stream().filter(n -> n.newTicketsIssued()).count());
    assertEquals(2, count("SELECT count(*) FROM payment_receipts WHERE booking_id=?", bookingId));
    assertEquals(
        1,
        count(
            "SELECT count(*) FROM payment_receipts WHERE booking_id=? AND"
                + " review_reason='DUPLICATE_PAYMENT'",
            bookingId));
    assertEquals(1, count("SELECT count(*) FROM payments WHERE booking_id=?", bookingId));
    assertEquals(2, ticketCount());
    verify(refunds).requestRefund(any(), eq("DUPLICATE_PAYMENT"));
  }

  @Test
  void paymentAndUserCancellationCannotSellAndReleaseSameStock() throws Exception {
    // Kiểm tra: thanh toán và hủy đồng thời không làm sai trạng thái tồn kho.
    parallel(
        2,
        n -> {
          if (n == 0) return confirmation.confirmPayment(notification());
          try {
            return bookingService.cancel(accountId, bookingCode());
          } catch (org.springframework.web.server.ResponseStatusException e) {
            assertEquals(409, e.getStatusCode().value());
            return e;
          }
        });
    assertEquals(0, stock("reserved_quantity"));
    if (bookingStatus().equals("CONFIRMED")) {
      assertEquals(2, stock("sold_quantity"));
      assertEquals(2, ticketCount());
    } else {
      assertEquals("CANCELLED", bookingStatus());
      assertEquals(0, stock("sold_quantity"));
      assertEquals(0, ticketCount());
      verify(refunds).requestRefund(any(), eq("ORDER_CANCELLED"));
    }
  }

  @Test
  void onTimePaymentRacingExpirationRecoversStockWithoutOverselling() throws Exception {
    // Kiểm tra: trả đúng hạn nhưng xử lý cùng lúc hết hạn vẫn cấp đúng số vé.
    jdbc.update(
        "UPDATE bookings SET booking_date=clock_timestamp()-INTERVAL '10"
            + " minutes',expires_at=clock_timestamp()-INTERVAL '1 minute' WHERE booking_id=?",
        bookingId);
    var n = notification();
    var onTime =
        new PaymentNotification(
            n.provider(),
            n.providerTransactionId(),
            n.bankReference(),
            n.accountNumber(),
            n.paymentCode(),
            n.amount(),
            Instant.now().minusSeconds(120),
            n.rawPayload());
    parallel(
        2,
        index -> {
          if (index == 0) return confirmation.confirmPayment(onTime);
          expiration.expire(accountId, bookingCode());
          return "expired";
        });
    assertCommitted();
  }

  @Test
  void shortageInSecondTypeDoesNotPartiallyRecoverExpiredOrder() {
    // Kiểm tra: đơn hết hạn thiếu loại vé thứ hai không bán dở loại vé thứ nhất.
    long otherType = addSecondType(1, 0);
    jdbc.update("UPDATE ticket_types SET sold_quantity=1 WHERE ticket_type_id=?", otherType);
    jdbc.update(
        "UPDATE bookings SET status='CANCELLED',cancel_reason='HOLD_EXPIRED' WHERE booking_id=?",
        bookingId);
    jdbc.update("UPDATE ticket_types SET reserved_quantity=0 WHERE ticket_type_id=?", typeId);
    assertFalse(confirmation.confirmPayment(notification()).newTicketsIssued());
    assertEquals(0, stock("sold_quantity"));
    assertEquals(0, ticketCount());
    assertEquals(
        1, count("SELECT sold_quantity FROM ticket_types WHERE ticket_type_id=?", otherType));
    verify(refunds).requestRefund(any(), eq("NO_STOCK_AFTER_EXPIRY"));
  }

  @Test
  void secondTypeFailureRollsBackFirstTypeSaleInRealTransaction() {
    // Kiểm tra: lỗi tồn kho loại vé thứ hai rollback cả loại thứ nhất.
    addSecondType(10, 0);
    assertThrows(IllegalStateException.class, () -> confirmation.confirmPayment(notification()));
    assertRolledBack();
  }

  @Test
  void multipleTypesIssueExactlyTheirQuantitiesAndSharedBuyer() {
    // Kiểm tra: đơn nhiều loại vé cấp đúng số lượng và dùng chung người mua.
    addSecondType(10, 1);
    assertTrue(confirmation.confirmPayment(notification()).newTicketsIssued());
    assertEquals(3, ticketCount());
    assertEquals(
        0,
        new BigDecimal("315000")
            .compareTo(
                jdbc.queryForObject(
                    "SELECT amount FROM payments WHERE booking_id=?",
                    BigDecimal.class,
                    bookingId)));
    assertEquals(
        3,
        count(
            "SELECT count(*) FROM tickets t JOIN booking_details d USING(booking_detail_id) WHERE"
                + " d.booking_id=? AND t.holder_email='rollback@example.invalid'",
            bookingId));
    assertEquals(
        3,
        count(
            "SELECT count(DISTINCT ticket_code) FROM tickets t JOIN booking_details d"
                + " USING(booking_detail_id) WHERE d.booking_id=?",
            bookingId));
  }

  @Test
  void historyUsesRealSqlWithoutDuplicatingReceiptAndIncludesRefundDetail() {
    // Kiểm tra: SQL lịch sử không đếm đôi và trả đủ dữ liệu hoàn tiền.
    confirmation.confirmPayment(notification());
    var duplicate = confirmation.confirmPayment(notification("-duplicate"));
    long refundId = insertRefund(duplicate.receiptId());
    refundRepository.applyGatewayResult(refundId, "SUCCEEDED", "RF-DB-TEST", null);
    var all =
        paymentService.getMyTransactions(accountId, new PaymentHistoryRequest(null, null, null));
    assertEquals(2, all.total());
    assertEquals(4, all.size());
    assertEquals(
        1,
        paymentService
            .getMyTransactions(accountId, new PaymentHistoryRequest("SUCCESS", 0, 4))
            .total());
    var detail = paymentService.getMyTransaction(accountId, "RCPT" + duplicate.receiptId());
    assertEquals("RF-DB-TEST", detail.refunds().getFirst().refundCode());
    assertEquals("DUPLICATE_PAYMENT", detail.refunds().getFirst().reason());
    assertEquals(0, new BigDecimal("210000").compareTo(detail.refunds().getFirst().amount()));
    assertNotNull(detail.refunds().getFirst().completedAt());
    assertEquals(
        0, paymentService.getMyTransactions(-1, new PaymentHistoryRequest(null, 0, 4)).total());
  }

  @Test
  void historyPaginationAndAmountMismatchStayScopedToOwner() {
    // Kiểm tra: phân trang lịch sử và trạng thái sai tiền khớp số liệu DB.
    var n = notification();
    for (int i = 0; i < 6; i++)
      confirmation.confirmPayment(
          new PaymentNotification(
              n.provider(),
              n.providerTransactionId() + i,
              "ref" + i,
              n.accountNumber(),
              n.paymentCode(),
              BigDecimal.ONE,
              n.paidAt(),
              "{}"));
    var first =
        paymentService.getMyTransactions(
            accountId, new PaymentHistoryRequest("REVIEW_REQUIRED", 0, 4));
    var second =
        paymentService.getMyTransactions(
            accountId, new PaymentHistoryRequest("REVIEW_REQUIRED", 1, 4));
    assertEquals(6, first.total());
    assertEquals(4, first.items().size());
    assertTrue(first.hasMore());
    assertEquals(2, second.items().size());
    assertFalse(second.hasMore());
    assertTrue(
        first.items().stream()
            .noneMatch(
                a ->
                    second.items().stream()
                        .anyMatch(b -> a.transactionCode().equals(b.transactionCode()))));
    assertEquals("PENDING", bookingStatus());
    assertEquals(0, ticketCount());
  }

  @Test
  void realTicketQueriesFilterAndCountEffectiveStatuses() {
    // Kiểm tra: danh sách vé và số lượng trạng thái lấy đúng từ DB thật.
    confirmation.confirmPayment(notification());
    var page = ticketService.getMyTickets(accountId, new TicketSearchRequest("ALL", null, 0, 1));
    assertEquals(2, page.total());
    assertTrue(page.hasMore());
    assertEquals(2L, page.statusCounts().get("VALID"));
    String code = page.items().getFirst().ticketCode();
    jdbc.update(
        "UPDATE tickets SET status='USED',is_checked_in=true,check_in_time=clock_timestamp() WHERE"
            + " ticket_code=?",
        code);
    assertEquals(
        1,
        ticketService.getMyTickets(accountId, new TicketSearchRequest("USED", code, 0, 4)).total());
    assertEquals(
        0, ticketService.getMyTickets(-1, new TicketSearchRequest("ALL", null, 0, 4)).total());
    jdbc.update("UPDATE shows SET status='COMPLETED' WHERE show_id=?", showId);
    var inactive =
        ticketService.getMyTickets(accountId, new TicketSearchRequest("INACTIVE", null, 0, 4));
    assertEquals(1, inactive.total());
    assertEquals("EXPIRED", inactive.items().getFirst().status());
  }

  @Test
  void refundAttemptClaimIsAtomicAndLimitedToThree() throws Exception {
    // Kiểm tra: DB chỉ cấp quyền xử lý một lần mỗi lượt và tối đa ba lượt.
    var n = notification();
    var result =
        confirmation.confirmPayment(
            new PaymentNotification(
                n.provider(),
                n.providerTransactionId(),
                n.bankReference(),
                n.accountNumber(),
                n.paymentCode(),
                BigDecimal.ONE,
                n.paidAt(),
                "{}"));
    long id = insertRefund(result.receiptId());
    assertEquals(
        1,
        parallel(8, index -> refundRepository.prepareAttempt(id)).stream()
            .mapToInt(Integer::intValue)
            .sum());
    for (int i = 0; i < 2; i++) {
      refundRepository.applyGatewayResult(id, "WAITING", null, "retry");
      assertEquals(1, refundRepository.prepareAttempt(id));
    }
    refundRepository.applyGatewayResult(id, "WAITING", null, "retry");
    assertEquals(0, refundRepository.prepareAttempt(id));
    assertEquals(3, count("SELECT attempt_count FROM refunds WHERE refund_id=?", id));
  }
}
