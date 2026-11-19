package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.RefundCommand;
import nhom03.natfuticket.dto.RefundResult;
import nhom03.natfuticket.dto.response.PaymentInfoResponse;
import nhom03.natfuticket.entity.Booking;

public interface PaymentGateway {
    String provider();

    PaymentNotification verifyAndParseWebhook(String rawBody, String signature, String timestamp);

    PaymentInfoResponse getPaymentInfo(Booking booking);

    RefundResult refund(RefundCommand command);

    RefundResult getRefund(String refundId);

    String findTransaction(String bankReference);
}
