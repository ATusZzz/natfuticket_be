package nhom03.natfuticket.repository;

import jakarta.persistence.LockModeType;

import nhom03.natfuticket.entity.Banner;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BannerRepository extends JpaRepository<Banner, Long> {
    Optional<Banner> findFirstByTargetUrlStartingWithOrderById(String prefix);

    @Query("SELECT b FROM Banner b WHERE b.targetUrl NOT LIKE concat(:prefix, '%')")
    Page<Banner> findManualBanners(@Param("prefix") String prefix, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Banner b WHERE b.id = :id")
    Optional<Banner> findForUpdate(@Param("id") Long id);

    @Query(
            "SELECT b FROM Banner b WHERE b.enabled = true AND b.targetUrl NOT LIKE concat(:prefix, '%') AND (b.startsAt IS NULL OR b.startsAt <="
                    + " :now) AND (b.endsAt IS NULL OR b.endsAt > :now) ORDER BY b.sortOrder, b.id")
    List<Banner> findActive(@Param("now") Instant now, @Param("prefix") String prefix, Pageable pageable);
}
