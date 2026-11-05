package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;
import nhom03.natfuticket.dto.response.MeResponse;
import nhom03.natfuticket.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    boolean existsByEmailIgnoreCase(String email);

    Optional<Account> findByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE LOWER(a.email) = LOWER(:email)")
    Optional<Account> findByEmailForUpdate(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountId = :accountId")
    Optional<Account> findByIdForUpdate(@Param("accountId") Long accountId);

    @Query("""
            SELECT new nhom03.natfuticket.dto.response.MeResponse(
                a.accountId, u.userId, a.email, a.role,
                u.fullName, u.phone, avatar.imageUrl
            )
            FROM Account a
            LEFT JOIN a.user u
            LEFT JOIN u.avatar avatar
            WHERE a.accountId = :accountId
              AND a.isActive = true
              AND a.isEmailVerified = true
            """)
    Optional<MeResponse> findMeByAccountId(@Param("accountId") Long accountId);
}
