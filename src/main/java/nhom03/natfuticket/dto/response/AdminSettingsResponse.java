package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

public record AdminSettingsResponse(
        Long version,
        int ticketHoldMinutes,
        int maxTicketsPerOrder,
        BigDecimal platformFeePercent,
        boolean enableRefunds,
        int refundDeadlineHours,
        String platformName,
        String supportEmail,
        String supportPhone,
        boolean maintenanceMode,
        Instant updatedAt) {}
