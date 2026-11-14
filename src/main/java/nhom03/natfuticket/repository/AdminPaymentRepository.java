package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AdminPaymentRepository
        extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {}
