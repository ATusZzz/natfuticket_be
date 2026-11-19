package nhom03.natfuticket.dto;

import java.math.BigDecimal;

public record RefundCommand(String transactionId, BigDecimal amount, String idempotencyKey) {}
