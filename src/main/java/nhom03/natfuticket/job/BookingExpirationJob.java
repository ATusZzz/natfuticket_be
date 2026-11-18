package nhom03.natfuticket.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.repository.BookingRepository;
import nhom03.natfuticket.service.BookingExpirationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name="app.bookings.expiration-job-enabled",havingValue="true",matchIfMissing=true)
public class BookingExpirationJob {
    private final BookingRepository repository;
    private final BookingExpirationService expirationService;

    @Scheduled(fixedDelay=60_000,initialDelay=60_000)
    public void expireBookings() {
        for(var order:repository.findExpiringRows()) {
            try { expirationService.expire(order.getAccountId(),order.getCode()); }
            catch (RuntimeException ex) { log.warn("Không thể xử lý đơn hết hạn {}: {}",order.getCode(),ex.getClass().getSimpleName()); }
        }
    }
}
