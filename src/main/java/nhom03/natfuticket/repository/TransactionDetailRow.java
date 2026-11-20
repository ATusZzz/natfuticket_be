package nhom03.natfuticket.repository;

public interface TransactionDetailRow extends TransactionHistoryRow {
    Long getBookingId();

    String getEmailStatus();
}
