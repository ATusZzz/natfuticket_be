package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.PaymentNotification;
import nhom03.natfuticket.dto.PaymentResult;

public interface PaymentConfirmationService {
    PaymentResult confirmPayment(PaymentNotification notification);

    void confirmFreeBooking(long bookingId);
}
