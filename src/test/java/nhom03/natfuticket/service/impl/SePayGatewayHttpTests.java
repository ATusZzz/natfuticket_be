package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import nhom03.natfuticket.config.SePayConfig;
import nhom03.natfuticket.dto.RefundCommand;
import nhom03.natfuticket.dto.SandboxTransferRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class SePayGatewayHttpTests {
  private MockRestServiceServer server;
  private SePayPaymentGateway gateway;
  private static final String BASE = "https://sepay.example.invalid/v2";

  @BeforeEach
  void setup() {
    RestClient.Builder client =
        RestClient.builder().baseUrl(BASE).defaultHeader("Authorization", "Bearer test-only");
    server = MockRestServiceServer.bindTo(client).build();
    SePayConfig config = mock(SePayConfig.class);
    lenient().when(config.getBankAccountId()).thenReturn("merchant-id");
    gateway = new SePayPaymentGateway(client.build(), config, JsonMapper.builder().build());
  }

  @AfterEach
  void verifyRequests() {
    server.verify();
  }

  @Test
  void refundSendsExactAmountAndIdempotencyHeader() {
    // Kiểm tra: request hoàn tiền chứa đúng endpoint, số tiền và khóa chống trùng.
    server
        .expect(requestTo(BASE + "/transactions/TX-1/refund"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer test-only"))
        .andExpect(header("X-Idempotency-Key", "stable-key"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{\"refund_amount\":105000}"))
        .andRespond(
            withSuccess(
                "{\"data\":{\"refund_id\":\"RF-1\",\"status\":\"succeeded\"}}",
                MediaType.APPLICATION_JSON));
    var result = gateway.refund(new RefundCommand("TX-1", new BigDecimal("105000"), "stable-key"));
    assertEquals("RF-1", result.refundId());
    assertEquals("succeeded", result.status());
  }

  @Test
  void refundStatusUsesConfiguredMerchantAndSavedRefundId() {
    // Kiểm tra: đối soát đúng tài khoản nhận và mã hoàn tiền đã lưu.
    server
        .expect(requestTo(BASE + "/bank-accounts/merchant-id/refunds/RF-1"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(
            withSuccess(
                "{\"data\":{\"refund_id\":\"RF-1\",\"status\":\"pending\"}}",
                MediaType.APPLICATION_JSON));
    assertEquals("pending", gateway.getRefund("RF-1").status());
  }

  @Test
  void lookupIgnoresUnrelatedReferenceAndOutgoingTransaction() {
    // Kiểm tra: chỉ khớp giao dịch tiền vào đúng mã tham chiếu.
    server
        .expect(
            requestTo(
                BASE
                    + "/transactions?bank_account_id=merchant-id&reference_number=SB-1&per_page=20"))
        .andRespond(
            withSuccess(
                """
                {"data":[{"id":"wrong","reference_number":"OTHER","amount_in":105000},
                {"id":"out","reference_number":"SB-1","amount_in":0},
                {"id":"correct","reference_number":"SB-1","amount_in":105000}]}
                """,
                MediaType.APPLICATION_JSON));
    assertEquals("correct", gateway.findTransaction("SB-1"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " "})
  void blankReferenceDoesNotMakeHttpRequest(String ref) {
    // Kiểm tra: thiếu mã tham chiếu không gửi yêu cầu tra cứu sai.
    assertEquals(
        409,
        assertThrows(ResponseStatusException.class, () -> gateway.findTransaction(ref))
            .getStatusCode()
            .value());
  }

  @Test
  void missingOriginalTransactionIsNotTreatedAsRefundable() {
    // Kiểm tra: không tìm được giao dịch gốc phải trả lỗi chưa thể hoàn tiền.
    server.expect(anything()).andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
    assertEquals(
        503,
        assertThrows(ResponseStatusException.class, () -> gateway.findTransaction("SB-1"))
            .getStatusCode()
            .value());
  }

  @Test
  void duplicateReferencesRequireReviewInsteadOfChoosingFirst() {
    // Kiểm tra: nhiều giao dịch khớp mã phải yêu cầu kiểm tra thủ công.
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                """
                {"data":[{"id":"1","reference_number":"SB-1","amount_in":1000},
                {"id":"2","reference_number":"SB-1","amount_in":1000}]}
                """,
                MediaType.APPLICATION_JSON));
    assertEquals(
        409,
        assertThrows(ResponseStatusException.class, () -> gateway.findTransaction("SB-1"))
            .getStatusCode()
            .value());
  }

  @ParameterizedTest
  @ValueSource(strings = {"in", "out"})
  void simulateSendsCorrectDirectionAccountAndContent(String direction) {
    // Kiểm tra: mô phỏng cộng hoặc trừ đúng tài khoản và nội dung chuyển tiền.
    String type = direction.equals("in") ? "payment_in" : "payment_out";
    server
        .expect(requestTo(BASE + "/transactions/simulate"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(
            content()
                .json(
                    "{\"type\":\""
                        + type
                        + "\",\"amount\":1000,\"bank_account_xid\":\"buyer-id\",\"overrides\":{\"content\":\"PAY-TEST\"}}"))
        .andRespond(withSuccess("{\"data\":{\"xid\":\"transfer-1\"}}", MediaType.APPLICATION_JSON));
    SandboxTransferRequest request =
        new SandboxTransferRequest("buyer-id", direction, new BigDecimal("1000"), "PAY-TEST");
    var result =
        direction.equals("in")
            ? gateway.createIncomingTransfer(request)
            : gateway.createOutgoingTransfer(request);
    assertEquals("transfer-1", result.transactionId());
  }

  @Test
  void incompleteSimulationResponseDoesNotReportSuccess() {
    // Kiểm tra: phản hồi thiếu mã chuyển tiền không được coi là thành công.
    server.expect(anything()).andRespond(withSuccess("{\"data\":{}}", MediaType.APPLICATION_JSON));
    assertEquals(
        503,
        assertThrows(
                ResponseStatusException.class, () -> gateway.createIncomingTransfer(transfer()))
            .getStatusCode()
            .value());
  }

  @Test
  void findTransferMatchesDirectionAmountAndExactContent() {
    // Kiểm tra: đối soát bước chuyển tiền bằng đúng số tiền và nội dung.
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                """
                {"data":[{"id":"wrong-amount","transaction_content":"PAY-TEST","amount_out":999},
                {"id":"wrong-content","transaction_content":"PAY-OTHER","amount_out":1000},
                {"id":"right","transaction_content":"PAY-TEST","amount_out":1000}]}
                """,
                MediaType.APPLICATION_JSON));
    assertEquals("right", gateway.findTransfer(transfer()));
  }

  @Test
  void noMatchingTransferReturnsUnknownWithoutCreatingNewTransfer() {
    // Kiểm tra: tra cứu không có kết quả không tự tạo giao dịch khác.
    server.expect(anything()).andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));
    assertNull(gateway.findTransfer(transfer()));
  }

  @Test
  void multipleMatchingTransfersAreRejected() {
    // Kiểm tra: nhiều bước chuyển tiền trùng nội dung phải được kiểm tra.
    server
        .expect(anything())
        .andRespond(
            withSuccess(
                """
                {"data":[{"id":"1","transaction_content":"PAY-TEST","amount_out":1000},
                {"id":"2","transaction_content":"PAY-TEST","amount_out":1000}]}
                """,
                MediaType.APPLICATION_JSON));
    assertEquals(
        409,
        assertThrows(ResponseStatusException.class, () -> gateway.findTransfer(transfer()))
            .getStatusCode()
            .value());
  }

  @ParameterizedTest
  @ValueSource(ints = {400, 429, 500, 503})
  void httpErrorsRemainVisibleToRefundService(int code) {
    // Kiểm tra: giữ mã lỗi HTTP để service quyết định thử lại hay cần kiểm tra.
    server.expect(anything()).andRespond(withStatus(HttpStatus.valueOf(code)));
    assertEquals(
        code,
        assertThrows(RestClientResponseException.class, () -> gateway.getRefund("RF-1"))
            .getStatusCode()
            .value());
  }

  @Test
  void readTimeoutIsNotConvertedIntoSuccessfulResult() {
    // Kiểm tra: timeout HTTP được truyền lên để lưu kết quả chưa xác định.
    server
        .expect(anything())
        .andRespond(withException(new SocketTimeoutException("test-only timeout")));
    assertThrows(ResourceAccessException.class, () -> gateway.getRefund("RF-1"));
  }

  private SandboxTransferRequest transfer() {
    return new SandboxTransferRequest("buyer-id", "out", new BigDecimal("1000"), "PAY-TEST");
  }
}
