package nhom03.natfuticket.service.impl;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import nhom03.natfuticket.dto.ReceiptData;
import nhom03.natfuticket.service.PDFService;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
public class PDFServiceImpl implements PDFService {
    private static final Color BRAND = new Color(201, 73, 50),
            INK = new Color(32, 37, 43),
            MUTED = new Color(104, 114, 124),
            PALE = new Color(246, 244, 239);

    @Override
    public byte[] createReceipt(ReceiptData r) {
        try {
            BaseFont base =
                    BaseFont.createFont(
                            "NotoSans-Regular.ttf",
                            BaseFont.IDENTITY_H,
                            BaseFont.EMBEDDED,
                            false,
                            new ClassPathResource("fonts/NotoSans-Regular.ttf")
                                    .getContentAsByteArray(),
                            null);
            Font normal = new Font(base, 10, Font.NORMAL, INK),
                    bold = new Font(base, 10, Font.BOLD, INK),
                    brand = new Font(base, 24, Font.BOLD, BRAND);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4, 44, 44, 40, 40);
            PdfWriter.getInstance(doc, out);
            doc.open();
            Paragraph logo = new Paragraph("NATFU Ticket", brand);
            logo.setSpacingAfter(14);
            doc.add(logo);
            Paragraph title =
                    new Paragraph("XÁC NHẬN THANH TOÁN", new Font(base, 18, Font.BOLD, INK));
            title.setSpacingAfter(6);
            doc.add(title);
            doc.add(
                    new Paragraph(
                            "Mã đơn: " + r.bookingCode(), new Font(base, 9, Font.NORMAL, MUTED)));
            doc.add(new Paragraph("Ngày xác nhận: " + date(r.paidAt()), normal));
            doc.add(Chunk.NEWLINE);
            PdfPTable info = new PdfPTable(new float[] {1, 1});
            info.setWidthPercentage(100);
            cell(info, "THÔNG TIN NGƯỜI MUA", bold, PALE);
            cell(info, "THÔNG TIN SỰ KIỆN", bold, PALE);
            cell(info, r.contactName() + "\n" + r.email() + "\n" + r.contactPhone(), normal, null);
            cell(
                    info,
                    r.eventTitle()
                            + "\n"
                            + r.showName()
                            + "\n"
                            + date(r.startsAt())
                            + "\n"
                            + r.venueName(),
                    normal,
                    null);
            doc.add(info);
            doc.add(Chunk.NEWLINE);
            PdfPTable lines = new PdfPTable(new float[] {.45f, 2.6f, .5f, 1.1f, 1.2f});
            lines.setWidthPercentage(100);
            lines.setHeaderRows(1);
            lines.setSplitLate(false);
            for (String h : new String[] {"STT", "Loại vé", "SL", "Đơn giá", "Thành tiền"})
                cell(lines, h, bold, PALE);
            int i = 1;
            for (ReceiptData.Item item : r.items()) {
                cell(lines, String.valueOf(i++), normal, null);
                cell(lines, item.name(), normal, null);
                cell(lines, String.valueOf(item.quantity()), normal, null);
                cell(lines, money(item.price()), normal, null);
                cell(lines, money(item.subtotal()), bold, null);
            }
            doc.add(lines);
            doc.add(Chunk.NEWLINE);
            PdfPTable sums = new PdfPTable(new float[] {3, 1.5f});
            sums.setWidthPercentage(100);
            cell(sums, "Tiền vé", normal, null);
            cell(sums, money(r.subtotal()), normal, null);
            cell(sums, "Phí nền tảng", normal, null);
            cell(sums, money(r.fee()), normal, null);
            cell(sums, "TỔNG THANH TOÁN", bold, PALE);
            cell(sums, money(r.total()), bold, PALE);
            doc.add(sums);
            doc.add(Chunk.NEWLINE);
            doc.add(
                    new Paragraph(
                            "Đã xác nhận • "
                                    + r.items().stream().mapToInt(ReceiptData.Item::quantity).sum()
                                    + " vé đã được phát hành.",
                            bold));
            doc.add(
                    new Paragraph(
                            "Đăng nhập NATFU Ticket để xem vé và mã QR có thời hạn trong mục Vé của"
                                + " tôi.",
                            normal));
            doc.add(Chunk.NEWLINE);
            doc.add(
                    new Paragraph(
                            "Chứng từ xác nhận giao dịch, không phải hóa đơn VAT.",
                            new Font(base, 8, Font.NORMAL, MUTED)));
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo PDF xác nhận.", ex);
        }
    }

    private void cell(PdfPTable table, String text, Font font, Color background) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, font));
        cell.setPadding(9);
        cell.setBorderColor(new Color(226, 222, 213));
        cell.setVerticalAlignment(Element.ALIGN_TOP);
        if (background != null) cell.setBackgroundColor(background);
        table.addCell(cell);
    }

    private String money(BigDecimal n) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(n) + " đ";
    }

    private String date(Instant d) {
        return DateTimeFormatter.ofPattern("HH:mm, dd/MM/yyyy")
                .withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
                .format(d);
    }
}
