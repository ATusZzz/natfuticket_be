package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Venue;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VenueRepository extends JpaRepository<Venue, Long> {
}
