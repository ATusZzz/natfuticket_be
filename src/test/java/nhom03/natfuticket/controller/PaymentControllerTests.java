package nhom03.natfuticket.controller;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import nhom03.natfuticket.dto.response.SandboxPaymentResponse;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.exception.GlobalExceptionHandler;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

class PaymentControllerTests {
  private final SePaySandboxService sandbox = mock(SePaySandboxService.class);
  private final EmailService email = mock(EmailService.class);
  private MockMvc mvc;

  @BeforeEach
  void setup() {
    Account account = new Account();
    account.setAccountId(4L);
    account.setRole(RoleEnum.CUSTOMER);
    var principal = new CustomerUserDetails(account);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    mvc =
        MockMvcBuilders.standaloneSetup(
                new PaymentController(mock(PaymentService.class), sandbox, email))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
  }

  @AfterEach
  void cleanup() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void payForwardsActorAndReturnsWaitingRatherThanPrematureConfirmation() throws Exception {
    // Kiểm tra: nút thanh toán chuyển đúng người mua và chỉ trả trạng thái chờ webhook.
    when(sandbox.pay(4L, "BK-TEST"))
        .thenReturn(new SandboxPaymentResponse("WAITING_CONFIRMATION", "Đang chờ xác nhận."));
    mvc.perform(post("/api/bookings/BK-TEST/payment"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("WAITING_CONFIRMATION"));
    verify(sandbox).pay(4L, "BK-TEST");
    verifyNoInteractions(email);
  }

  @Test
  void resendForwardsActorAndReturnsAcceptedDeliveryMessage() throws Exception {
    // Kiểm tra: gửi lại email truyền đúng chủ đơn và trả thông báo đang gửi.
    mvc.perform(post("/api/bookings/BK-TEST/resend-confirmation-email"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.message").value("Đang gửi email xác nhận."));
    verify(email).resendConfirmationEmail(4L, "BK-TEST");
    verifyNoInteractions(sandbox);
  }

  @Test
  void paymentTimeoutReturns503WithoutSuccessBody() throws Exception {
    // Kiểm tra: lỗi thanh toán trả đúng mã HTTP và không có dữ liệu thành công.
    when(sandbox.pay(4L, "BK-TEST"))
        .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa rõ kết quả."));
    mvc.perform(post("/api/bookings/BK-TEST/payment"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.message").value("Chưa rõ kết quả."));
  }
}
