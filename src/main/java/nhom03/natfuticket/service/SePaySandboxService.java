package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.response.SandboxPaymentResponse;

public interface SePaySandboxService {
    SandboxPaymentResponse pay(long accountId, String code);

    void completeRefundTransfer(long refundId);
}
