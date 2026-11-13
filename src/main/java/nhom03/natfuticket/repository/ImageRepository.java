package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Image;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ImageRepository extends JpaRepository<Image, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM Image i WHERE i.event.eventId = :eventId")
    void deleteAllByEventId(@Param("eventId") Long eventId);

public interface ImageRepository extends JpaRepository<Image, Long> {
}
