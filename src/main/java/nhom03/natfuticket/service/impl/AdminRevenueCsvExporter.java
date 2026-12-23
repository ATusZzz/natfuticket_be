package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.response.AdminRevenueResponse.EventReconciliation;
import nhom03.natfuticket.repository.AdminReportRepository.TransactionRow;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

final class AdminRevenueCsvExporter {
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    private AdminRevenueCsvExporter() {
        output.writeBytes("\uFEFF".getBytes(StandardCharsets.UTF_8));
    }

    static byte[] payouts(
            List<nhom03.natfuticket.repository.AdminPayoutRepository.Settlement> rows,
            ZoneId zone) {
        var csv = new AdminRevenueCsvExporter();
        var time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(zone);
        csv.row(
                "Mã đối soát",
                "Sự kiện",
                "Ban tổ chức",
                "Trạng thái",
                "Tổng hợp lệ",
                "Phí nền tảng",
                "Tiền BTC",
                "Mã giao dịch",
                "Ngày chuyển",
                "Cần kiểm tra");
        for (var row : rows) {
            csv.row(
                    row.getPayoutCode(),
                    row.getEventName(),
                    row.getOrganizerName(),
                    row.getState(),
                    row.getGross(),
                    row.getFees(),
                    row.getNet(),
                    row.getTransactionCode(),
                    row.getTransferredAt() == null ? "" : time.format(row.getTransferredAt()),
                    row.getBlocker());
        }
        return csv.output.toByteArray();
    }

    static byte[] events(List<EventReconciliation> rows) {
        var csv = new AdminRevenueCsvExporter();
        csv.row(
                "Mã sự kiện",
                "Tên sự kiện",
                "Nhà tổ chức",
                "Số vé đã bán",
                "Tổng vé mở bán",
                "Doanh thu còn lại",
                "Phí dự kiến",
                "Phí nền tảng",
                "Đã chuyển Organizer",
                "Chênh lệch trong kỳ",
                "Trạng thái");
        for (var row : rows) {
            csv.row(
                    row.eventId(),
                    row.eventName(),
                    row.organizerName(),
                    row.ticketsSold(),
                    row.totalTickets(),
                    row.netGmv(),
                    row.estimatedPlatformFee(),
                    row.mixedSources() ? "" : row.platformRevenue(),
                    row.mixedSources() ? "" : row.paidToOrganizer(),
                    row.mixedSources() ? "" : row.pendingPayout(),
                    row.status());
        }
        return csv.output.toByteArray();
    }

    static byte[] transactions(Stream<TransactionRow> rows, ZoneId zone) {
        var csv = new AdminRevenueCsvExporter();
        var time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone);
        csv.row(
                "Mã giao dịch",
                "Mã đơn",
                "Thời gian thanh toán (" + zone.getId() + ")",
                "Cổng thanh toán",
                "Trạng thái đơn",
                "Thanh toán thành công",
                "Giá trị thuộc đơn đã hoàn",
                "Doanh thu còn lại");
        rows.forEachOrdered(
                row ->
                        csv.row(
                                row.getTransactionCode(),
                                row.getBookingCode(),
                                time.format(row.getPaymentTime()),
                                row.getPaymentMethod(),
                                row.getBookingStatus(),
                                row.getGrossAmount(),
                                row.getRefundedBookingAmount(),
                                row.getGrossAmount().subtract(row.getRefundedBookingAmount())));
        return csv.output.toByteArray();
    }

    private void row(Object... values) {
        var line = new StringBuilder();
        for (Object value : values) {
            if (!line.isEmpty()) line.append(',');
            if (value instanceof BigDecimal amount) {
                line.append(amount.toPlainString());
            } else if (value instanceof Number) {
                line.append(value);
            } else {
                String text = value == null ? "" : value.toString();
                String trimmed = text.stripLeading();
                // Chặn công thức Excel ở ô văn bản, vẫn giữ số công nợ âm là số.
                line.append('"');
                if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) line.append('\'');
                line.append(text.replace("\"", "\"\"")).append('"');
            }
        }
        output.writeBytes(line.append("\r\n").toString().getBytes(StandardCharsets.UTF_8));
    }
}
