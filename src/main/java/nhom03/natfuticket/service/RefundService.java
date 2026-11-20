package nhom03.natfuticket.service;

import nhom03.natfuticket.entity.PaymentReceipt;

public interface RefundService {
    Long requestRefund(PaymentReceipt receipt, String reason);

    void executeRefund(long refundId);

    void checkRefund(long refundId);

    void retryRefund(long refundId);
}
