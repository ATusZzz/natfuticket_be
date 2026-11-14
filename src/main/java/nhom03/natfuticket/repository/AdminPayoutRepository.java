package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payout;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface AdminPayoutRepository extends JpaRepository<Payout, Long> {
    List<Payout>
            findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDescPayoutIdDesc(
                    Instant from, Instant until, Pageable pageable);
}
