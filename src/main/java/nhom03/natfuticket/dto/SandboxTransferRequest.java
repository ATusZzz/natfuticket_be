package nhom03.natfuticket.dto;

import java.math.BigDecimal;

public record SandboxTransferRequest(
        String bankAccountId, String direction, BigDecimal amount, String content) {}
