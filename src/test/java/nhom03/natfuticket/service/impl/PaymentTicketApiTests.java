package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.*;
import nhom03.natfuticket.dto.request.*;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PaymentTicketApiTests extends PaymentDatabaseFixture {
  @Test
  void maintenanceAllowsOnlyVerifiedSePayNotificationsAndStillBlocksCustomers() throws Exception {
    Boolean previous =
        jdbc.queryForObject(
            "SELECT maintenance_mode FROM system_settings WHERE settings_id=1", Boolean.class);
    try {
      jdbc.update("UPDATE system_settings SET maintenance_mode=true WHERE settings_id=1");
      mvc.perform(get("/api/events")).andExpect(status().isServiceUnavailable());
      mvc.perform(get("/api/users/transactions").with(user(actor(accountId, RoleEnum.CUSTOMER))))
          .andExpect(status().isServiceUnavailable());
      mvc.perform(post("/api/bookings").with(user(actor(accountId, RoleEnum.CUSTOMER))).with(csrf()))
          .andExpect(status().isServiceUnavailable());
      rejectUnsignedWebhook();
      confirmSignedWebhookTwice();
    } finally {
      jdbc.update("UPDATE system_settings SET maintenance_mode=? WHERE settings_id=1", previous);
    }
  }

  @Test
  void signedWebhookWithoutLoginConfirmsOnceAndCanBeReplayed() throws Exception {
    confirmSignedWebhookTwice();
  }

  private void confirmSignedWebhookTwice() throws Exception {
    // Kiểm tra: webhook có chữ ký hợp lệ không cần đăng nhập và không cấp vé trùng.
    String timestamp = Long.toString(Instant.now().getEpochSecond());
    String paidAt =
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
            .format(Instant.now());
    String raw =
        "{\"id\":\""
            + transactionId
            + "\",\"transactionDate\":\""
            + paidAt
            + "\",\"accountNumber\":\"rollback-merchant\",\"code\":\""
            + paymentCode
            + "\",\"transferType\":\"in\",\"transferAmount\":210000,\"referenceCode\":\"SB-HTTP\"}";
    javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
    mac.init(
        new javax.crypto.spec.SecretKeySpec(
            "test-only".getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
    String signature =
        "sha256="
            + java.util.HexFormat.of()
                .formatHex(
                    mac.doFinal(
                        (timestamp + "." + raw).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    for (int i = 0; i < 2; i++)
      mvc.perform(
              post("/api/payments/sepay/webhook")
                  .contentType("application/json")
                  .header("X-SePay-Timestamp", timestamp)
                  .header("X-SePay-Signature", signature)
                  .content(raw))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.success").value(true));
    assertCommitted();
    verify(email, times(1)).sendPaymentConfirmationAsync(bookingId);
  }

  @Test
  void ownedListsAndTicketDetailReturnCommittedDataWithNoStoreHeaders() throws Exception {
    // Kiểm tra: API danh sách và chi tiết vé trả dữ liệu đã commit của người mua.
    confirmation.confirmPayment(notification());
    var principal = user(actor(accountId, RoleEnum.CUSTOMER));
    mvc.perform(get("/api/users/transactions").with(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(1))
        .andExpect(jsonPath("$.size").value(4))
        .andExpect(header().string("Cache-Control", "no-store"));
    mvc.perform(get("/api/users/tickets").with(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(2))
        .andExpect(jsonPath("$.size").value(4));
    String code =
        ticketService
            .getMyTickets(accountId, new TicketSearchRequest("ALL", null, 0, 4))
            .items()
            .getFirst()
            .ticketCode();
    mvc.perform(get("/api/users/tickets/" + code).with(principal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holderEmail").value("rollback@example.invalid"))
        .andExpect(header().string("Cache-Control", "no-store"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/api/bookings/missing/payment",
        "/api/users/transactions",
        "/api/users/transactions/missing",
        "/api/users/tickets",
        "/api/users/tickets/missing",
        "/api/users/tickets/missing/qr"
      })
  void customerGetApisRejectGuestsAndOtherRoles(String path) throws Exception {
    // Kiểm tra: API thanh toán và vé yêu cầu đúng vai trò CUSTOMER.
    mvc.perform(get(path)).andExpect(status().isUnauthorized());
    for (RoleEnum role : List.of(RoleEnum.ADMIN, RoleEnum.ORGANIZER, RoleEnum.STAFF))
      mvc.perform(get(path).with(user(actor(accountId, role)))).andExpect(status().isForbidden());
  }

  @Test
  void paymentRequiresAuthenticationRoleAndCsrf() throws Exception {
    // Kiểm tra: API thanh toán yêu cầu đăng nhập, vai trò CUSTOMER và CSRF.
    String path = "/api/bookings/" + bookingCode() + "/payment";
    mvc.perform(post(path).with(csrf())).andExpect(status().isUnauthorized());
    mvc.perform(post(path).with(user(actor(accountId, RoleEnum.STAFF))).with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(post(path).with(user(actor(accountId, RoleEnum.CUSTOMER))))
        .andExpect(status().isForbidden());
  }

  @Test
  void customerApisValidatePaginationStatusAndQueryLength() throws Exception {
    // Kiểm tra: từ chối bộ lọc và phân trang vượt giới hạn của API.
    for (String endpoint : List.of("transactions", "tickets"))
      for (String query : List.of("page=-1", "size=0", "size=5", "status=UNKNOWN"))
        mvc.perform(
                get("/api/users/" + endpoint + "?" + query)
                    .with(user(actor(accountId, RoleEnum.CUSTOMER))))
            .andExpect(status().isBadRequest());
    mvc.perform(
            get("/api/users/tickets")
                .param("q", "x".repeat(101))
                .with(user(actor(accountId, RoleEnum.CUSTOMER))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void customerCannotReadAnotherOwnersPaymentTransactionOrTicketQr() throws Exception {
    // Kiểm tra: CUSTOMER không đọc đơn, giao dịch hoặc QR của người khác.
    mvc.perform(
            get("/api/bookings/" + bookingCode() + "/payment")
                .with(user(actor(-1L, RoleEnum.CUSTOMER))))
        .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/bookings/" + bookingCode() + "/payment")
                .with(user(actor(accountId, RoleEnum.CUSTOMER))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"));
    confirmation.confirmPayment(notification());
    String tx =
        paymentService
            .getMyTransactions(accountId, new PaymentHistoryRequest(null, 0, 4))
            .items()
            .getFirst()
            .transactionCode();
    String ticket =
        ticketService
            .getMyTickets(accountId, new TicketSearchRequest("ALL", null, 0, 4))
            .items()
            .getFirst()
            .ticketCode();
    for (String path :
        List.of(
            "/api/users/transactions/" + tx,
            "/api/users/tickets/" + ticket,
            "/api/users/tickets/" + ticket + "/qr"))
      mvc.perform(get(path).with(user(actor(-1L, RoleEnum.CUSTOMER))))
          .andExpect(status().isNotFound());
    mvc.perform(
            get("/api/users/transactions/" + tx).with(user(actor(accountId, RoleEnum.CUSTOMER))))
        .andExpect(status().isOk());
    mvc.perform(
            get("/api/users/tickets/" + ticket + "/qr")
                .with(user(actor(accountId, RoleEnum.CUSTOMER))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isString());
  }

  @Test
  void unsignedWebhookIsRejectedWithoutSessionAndWithoutDbWrites() throws Exception {
    rejectUnsignedWebhook();
  }

  private void rejectUnsignedWebhook() throws Exception {
    // Kiểm tra: webhook không cần phiên đăng nhập nhưng bắt buộc chữ ký đúng.
    mvc.perform(post("/api/payments/sepay/webhook").contentType("application/json").content("{}"))
        .andExpect(status().isUnauthorized());
    assertEquals(0, count("SELECT count(*) FROM payment_receipts WHERE booking_id=?", bookingId));
    assertRolledBack();
  }
}
