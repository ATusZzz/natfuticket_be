package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.CategoryResponse;
import nhom03.natfuticket.repository.CategoryRepository;
import nhom03.natfuticket.service.CategoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;

    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> findAllActive() {
        return categoryRepository.findAllByIsActiveTrueOrderByName()
                .stream()
                .map(c -> new CategoryResponse(c.getCategoryId(), c.getName(), c.getSlug()))
                .toList();
    }
}
