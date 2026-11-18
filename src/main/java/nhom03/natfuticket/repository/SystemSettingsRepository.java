package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;

import nhom03.natfuticket.entity.SystemSettings;

import org.springframework.data.jpa.repository.*;

import java.util.Optional;


public interface SystemSettingsRepository extends JpaRepository<SystemSettings, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SystemSettings s WHERE s.id = 1")
    Optional<SystemSettings> findForUpdate();

    @Query(value = """
            SELECT ticket_hold_minutes AS "holdMinutes",max_tickets_per_order AS "maxTickets",platform_fee_percent AS "feePercent" FROM system_settings WHERE settings_id=1
            """, nativeQuery = true)
    Optional<BookingSettingsRow> findSettingsRow();
}
