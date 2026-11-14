package nhom03.natfuticket.dto.response;

import java.math.BigDecimal;

public record PlatformConfigResponse(
        int ticketHoldMinutes,
        int maxTicketsPerOrder,
        BigDecimal platformFeePercent,
        boolean enableRefunds,
        int refundDeadlineHours,
        String platformName,
        String supportEmail,
        String supportPhone,
        boolean maintenanceMode) {}
