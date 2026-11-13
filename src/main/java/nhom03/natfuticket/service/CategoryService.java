package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.response.CategoryResponse;

import java.util.List;

public interface CategoryService {
    List<CategoryResponse> findAllActive();
}
