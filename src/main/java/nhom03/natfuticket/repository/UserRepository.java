package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @Query("""
            SELECT u
            FROM User u
            JOIN FETCH u.account a
            LEFT JOIN FETCH u.avatar
            WHERE a.accountId = :accountId
            """)
    Optional<User> findProfileByAccountId(@Param("accountId") Long accountId);
}
