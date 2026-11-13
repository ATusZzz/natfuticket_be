package nhom03.natfuticket.repository;

import nhom03.natfuticket.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Integer> {

    List<Category> findAllByIsActiveTrueOrderByName();

    Optional<Category> findByCategoryIdAndIsActiveTrue(Integer categoryId);
}
