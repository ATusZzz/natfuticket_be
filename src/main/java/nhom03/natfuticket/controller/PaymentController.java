package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.PaymentHistoryRequest;
import nhom03.natfuticket.dto.response.MessageResponse;
import nhom03.natfuticket.dto.response.PaymentDetailResponse;
import nhom03.natfuticket.dto.response.PaymentHistoryResponse;
import nhom03.natfuticket.dto.response.PaymentInfoResponse;
import nhom03.natfuticket.dto.response.SandboxPaymentResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.EmailService;
import nhom03.natfuticket.service.PaymentService;
import nhom03.natfuticket.service.SePaySandboxService;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService payments;
    private final SePaySandboxService sandbox;
    private final EmailService email;

    @GetMapping("/api/bookings/{code}/payment")
    public ResponseEntity<PaymentInfoResponse> getPaymentInfo(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(payments.getPaymentInfo(actor.getAccount().getAccountId(), code));
    }

    @PostMapping("/api/bookings/{code}/payment")
    public SandboxPaymentResponse pay(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        return sandbox.pay(actor.getAccount().getAccountId(), code);
    }

    @GetMapping("/api/users/transactions")
    public ResponseEntity<PaymentHistoryResponse> getMyTransactions(
            @AuthenticationPrincipal CustomerUserDetails actor,
            @Valid @ModelAttribute PaymentHistoryRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(payments.getMyTransactions(actor.getAccount().getAccountId(), request));
    }

    @GetMapping("/api/users/transactions/{code}")
    public ResponseEntity<PaymentDetailResponse> getMyTransaction(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(payments.getMyTransaction(actor.getAccount().getAccountId(), code));
    }

    @PostMapping("/api/bookings/{code}/resend-confirmation-email")
    public MessageResponse resendConfirmationEmail(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        email.resendConfirmationEmail(actor.getAccount().getAccountId(), code);
        return new MessageResponse("Đang gửi email xác nhận.");
    }
}
