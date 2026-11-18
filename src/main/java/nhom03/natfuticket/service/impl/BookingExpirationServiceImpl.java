package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.service.TicketReservationService;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import java.time.Instant;
import nhom03.natfuticket.service.BookingExpirationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BookingExpirationServiceImpl implements BookingExpirationService {
    private final BookingRepository repository;
    private final UserRepository users;
    private final TicketReservationService reservations;

    @Override @Transactional
    public void expire(long accountId,String code) {
        repository.setLockTimeout();
        long userId=users.lockOwner(accountId);
        var order=repository.findOwnedRow(userId,code).orElseThrow(() -> new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn đặt vé."));
        var now=Instant.parse(repository.databaseTime());
        if ("PENDING".equals(order.getStatus()) && !Instant.parse(order.getExpiresAt()).isAfter(now))
            reservations.release(order.getId(),"HOLD_EXPIRED",now);
    }
}
