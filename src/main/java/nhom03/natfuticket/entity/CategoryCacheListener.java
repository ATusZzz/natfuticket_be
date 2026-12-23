package nhom03.natfuticket.entity;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.service.HomepageCacheService;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CategoryCacheListener {
    private final ObjectProvider<HomepageCacheService> cache;

    @PostPersist
    @PostUpdate
    @PostRemove
    public void onChange(Category category) {
        cache.ifAvailable(service ->
                service.invalidateAfterCommit(HomepageCacheService.Section.CATEGORIES));
    }
}
