package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    @Query(
            "select p from Payment p where p.booking.bookingId=:id and"
                    + " p.status=nhom03.natfuticket.enums.PaymentStatusEnum.SUCCESS")
    List<Payment> findSuccessful(long id);
}
