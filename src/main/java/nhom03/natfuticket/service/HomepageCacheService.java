package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.EventSearchRequest;
import nhom03.natfuticket.dto.response.CategoryResponse;
import nhom03.natfuticket.dto.response.EventSearchResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;

import java.util.List;
import java.util.function.Supplier;

public interface HomepageCacheService {
    enum Section {
        BANNERS,
        FEATURED,
        UPCOMING,
        CATEGORIES
    }

    // Uncached behavior for services constructed outside Spring.
    HomepageCacheService DISABLED = new HomepageCacheService() {};

    default List<CategoryResponse> categories(Supplier<List<CategoryResponse>> load) {
        return load.get();
    }

    default List<PublicBannerResponse> banners(Supplier<List<PublicBannerResponse>> load) {
        return load.get();
    }

    default EventSearchResponse events(
            EventSearchRequest request, Supplier<EventSearchResponse> load) {
        return load.get();
    }

    default void invalidateAfterCommit(Section... sections) {}

    default void inventoryChanged() {
        invalidateAfterCommit(Section.FEATURED, Section.UPCOMING);
    }

    default void publicationChanged() {
        invalidateAfterCommit(Section.BANNERS, Section.FEATURED, Section.UPCOMING);
    }
}
