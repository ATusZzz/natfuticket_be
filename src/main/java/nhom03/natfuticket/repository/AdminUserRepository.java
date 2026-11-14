package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;

import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.enums.RoleEnum;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AdminUserRepository
        extends JpaRepository<Account, Long>, JpaSpecificationExecutor<Account> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "SELECT a FROM Account a WHERE a.role = nhom03.natfuticket.enums.RoleEnum.ADMIN ORDER"
                    + " BY a.accountId")
    List<Account> lockAdministrators();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountId = :id")
    Optional<Account> findForUpdate(@Param("id") Long id);

    @Query(
            "SELECT a.accountId FROM Account a WHERE a.accountId = :id AND a.role ="
                    + " nhom03.natfuticket.enums.RoleEnum.ADMIN AND a.isActive = true AND"
                    + " a.isEmailVerified = true")
    Optional<Long> findActiveAdministratorId(@Param("id") Long id);

    long countByRoleAndIsActiveTrueAndIsEmailVerifiedTrue(RoleEnum role);

    long countByIsActiveTrue();
}
