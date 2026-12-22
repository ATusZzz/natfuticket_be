package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import nhom03.natfuticket.dto.response.AdminRevenueResponse.EventReconciliation;
import nhom03.natfuticket.repository.AdminReportRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

class AdminRevenueCsvExporterTest {
    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+1", "-1", "@text", "  =1"})
    void protectsTextCellsAndKeepsNegativeBalanceNumeric(String title) {
        var event =
                new EventReconciliation(
                        7L,
                        title,
                        "Đêm, \"nhạc\"",
                        2,
                        BigDecimal.TEN,
                        BigDecimal.ONE,
                        BigDecimal.TEN,
                        new BigDecimal("-1.00"),
                        "NEGATIVE_BALANCE");
        String csv =
                new String(AdminRevenueCsvExporter.events(List.of(event)), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF\"Mã sự kiện\""));
        assertEquals(
                "7,\"'" + title + "\",\"Đêm, \"\"nhạc\"\"\",2,10,1,10,-1.00,\"NEGATIVE_BALANCE\"",
                csv.lines().toList().get(1));
    }

    @Test
    void formatsTransactionTimeAndNetAmount() {
        var row = mock(AdminReportRepository.TransactionRow.class);
        when(row.getPaymentTime()).thenReturn(Instant.parse("2024-02-28T17:00:00Z"));
        when(row.getGrossAmount()).thenReturn(new BigDecimal("120.50"));
        when(row.getRefundedBookingAmount()).thenReturn(new BigDecimal("10.25"));
        var csv =
                new String(
                        AdminRevenueCsvExporter.transactions(
                                java.util.stream.Stream.of(row), ZoneId.of("Asia/Ho_Chi_Minh")),
                        StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFF\"Mã giao dịch\""));
        assertTrue(csv.contains("\"2024-02-29 00:00:00\""));
        assertTrue(csv.endsWith(",120.50,10.25,110.25\r\n"));
    }
}
