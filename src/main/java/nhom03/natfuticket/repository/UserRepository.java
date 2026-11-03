package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
}
