package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.CategoryResponse;
import nhom03.natfuticket.repository.CategoryRepository;
import nhom03.natfuticket.service.CategoryService;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;

    private final HomepageCacheService homepageCache;

    @Override
    public List<CategoryResponse> findAllActive() {
        return homepageCache.categories(this::loadActive);
    }

    private List<CategoryResponse> loadActive() {
        return categoryRepository.findAllByIsActiveTrueOrderByName()
                .stream()
                .map(c -> new CategoryResponse(c.getCategoryId(), c.getName(), c.getSlug()))
                .toList();
    }
}
