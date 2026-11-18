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

    @Query(value = """
            SELECT u.user_id FROM users u JOIN accounts a ON a.account_id=u.account_id
            WHERE a.account_id=:accountId AND a.role='CUSTOMER' AND a.is_active AND a.is_email_verified FOR UPDATE OF u
            """, nativeQuery = true)
    Optional<Long> findCustomerForUpdate(@Param("accountId") long accountId);

    @Query(value = """
            SELECT user_id FROM users WHERE account_id=:accountId FOR UPDATE
            """, nativeQuery = true)
    long lockOwner(@Param("accountId") long accountId);
}
