package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.ReceiptData;

public interface PDFService {
    byte[] createReceipt(ReceiptData data);
}
