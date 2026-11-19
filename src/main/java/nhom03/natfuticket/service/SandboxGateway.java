package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.SandboxTransferRequest;
import nhom03.natfuticket.dto.SandboxTransferResult;

public interface SandboxGateway {
    SandboxTransferResult createIncomingTransfer(SandboxTransferRequest request);

    SandboxTransferResult createOutgoingTransfer(SandboxTransferRequest request);

    String findTransfer(SandboxTransferRequest request);
}
