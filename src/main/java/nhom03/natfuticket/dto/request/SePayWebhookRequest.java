package nhom03.natfuticket.dto.request;

import java.math.BigDecimal;

public record SePayWebhookRequest(
        String id,
        String gateway,
        String transactionDate,
        String accountNumber,
        String code,
        String content,
        String transferType,
        BigDecimal transferAmount,
        String referenceCode) {}
