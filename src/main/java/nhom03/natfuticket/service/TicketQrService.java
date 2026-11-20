package nhom03.natfuticket.service;

import nhom03.natfuticket.entity.Ticket;

public interface TicketQrService {
    String createReferenceHash();

    String createToken(Ticket ticket);

    io.jsonwebtoken.Claims verifyToken(String token);
}
