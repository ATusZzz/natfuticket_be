package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.PaymentHistoryRequest;
import nhom03.natfuticket.dto.response.PaymentDetailResponse;
import nhom03.natfuticket.dto.response.PaymentHistoryResponse;
import nhom03.natfuticket.dto.response.PaymentInfoResponse;

public interface PaymentService {
    PaymentInfoResponse getPaymentInfo(long accountId, String code);

    void processNotification(String rawBody, String signature, String timestamp);

    PaymentHistoryResponse getMyTransactions(long accountId, PaymentHistoryRequest request);

    PaymentDetailResponse getMyTransaction(long accountId, String code);
}
