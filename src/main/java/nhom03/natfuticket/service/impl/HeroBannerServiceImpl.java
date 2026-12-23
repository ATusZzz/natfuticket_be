package nhom03.natfuticket.service.impl;

import lombok.Setter;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.HashSet;
import nhom03.natfuticket.dto.request.HeroOrderRequest;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.*;
import nhom03.natfuticket.entity.Banner;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.repository.AdminEventRepository;
import nhom03.natfuticket.repository.BannerRepository;
import nhom03.natfuticket.repository.HeroBannerRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.HeroBannerService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriUtils;

@Service
@RequiredArgsConstructor
public class HeroBannerServiceImpl implements HeroBannerService {
    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;

    private static final int LIMIT = 20;
    private final HeroBannerRepository hero;
    private final BannerRepository banners;
    private final AdminEventRepository events;
    private final AdminAuditService audit;

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AdminPageResponse<HeroEventResponse> upcoming(String query, int page, int size) {
        if (page < 0 || page > 100000 || size < 1 || size > 50 || query.length() > 160) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bộ lọc sự kiện không hợp lệ.");
        }
        return AdminPageResponse.from(hero.upcoming(query.strip(), PageRequest.of(page, size))
                .map(item -> usableHeroImage(item.imageUrl()) ? item
                        : new HeroEventResponse(item.eventId(), item.title(), null, item.nextShow())));
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<HeroSelectionResponse> selected() {
        return hero.selected();
    }

    @Override
    public List<PublicBannerResponse> visible() {
        return homepageCache.banners(this::loadVisible);
    }

    private List<PublicBannerResponse> loadVisible() {
        List<PublicBannerResponse> selected = hero.visible();
        return selected.isEmpty() ? hero.fallback() : selected;
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public void select(long eventId, long actorId) {
        hero.lockSelection();
        Event event = events.findForUpdate(eventId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        HeroEventResponse upcoming = hero.upcoming(eventId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "Sự kiện đã đổi trạng thái hoặc không còn suất sắp diễn."));
        if (!usableHeroImage(upcoming.imageUrl())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sự kiện chưa có banner hoặc ảnh bìa hợp lệ.");
        }
        String eventLink = HeroBannerRepository.LINK_PREFIX + eventId + "&slug=";
        String link = eventLink
                + UriUtils.encode(event.getSlug(), StandardCharsets.UTF_8);
        Banner banner = banners.findFirstByTargetUrlStartingWithOrderById(eventLink).orElseGet(Banner::new);
        if (Boolean.TRUE.equals(banner.getEnabled())) return;
        if (hero.selected().size() >= LIMIT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đã chọn đủ 20 sự kiện. Hãy gỡ một sự kiện trước.");
        }
        String before = banner.getId() == null ? null : "enabled=false";
        banner.setTargetUrl(link);
        banner.setTitle(upcoming.title());
        banner.setImageUrl(upcoming.imageUrl());
        banner.setSortOrder(10000); // New selections follow explicitly ordered slides.
        banner.setEnabled(true);
        banners.saveAndFlush(banner);
        audit.record(actorId, "BANNER", banner.getId(), "SELECT_HERO_EVENT",
                "Đưa sự kiện lên trang chủ", before, link);
        homepageCache.invalidateAfterCommit(HomepageCacheService.Section.BANNERS);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public void reorder(HeroOrderRequest request, long actorId) {
        hero.lockSelection();
        List<Long> current = hero.selected().stream().map(HeroSelectionResponse::id).toList();
        if (!current.equals(request.previous())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Danh sách đã thay đổi. Vui lòng tải lại.");
        }
        if (current.size() != request.order().size()
                || !new HashSet<>(request.order()).equals(new HashSet<>(current))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thứ tự sự kiện không hợp lệ.");
        }
        if (current.equals(request.order())) return;
        for (int i = 0; i < request.order().size(); i++) {
            Banner banner = banners.findById(request.order().get(i)).orElseThrow();
            banner.setSortOrder(i);
        }
        banners.flush();
        audit.record(actorId, "BANNER", request.order().get(0), "REORDER_HERO_EVENTS",
                "Sắp xếp sự kiện trên trang chủ", current.toString(), request.order().toString());
        homepageCache.invalidateAfterCommit(HomepageCacheService.Section.BANNERS);
    }

    private boolean usableHeroImage(String url) {
        if (url == null || url.isBlank()) return false;
        try {
            java.net.URI uri = java.net.URI.create(url);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public void remove(long bannerId, long actorId) {
        hero.lockSelection();
        Banner banner = banners.findForUpdate(bannerId)
                .filter(b -> b.getTargetUrl().startsWith(HeroBannerRepository.LINK_PREFIX))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lựa chọn."));
        if (!banner.getEnabled()) return;
        banner.setEnabled(false);
        banners.saveAndFlush(banner);
        audit.record(actorId, "BANNER", bannerId, "REMOVE_HERO_EVENT",
                "Gỡ sự kiện khỏi trang chủ", banner.getTargetUrl(), "enabled=false");
        homepageCache.invalidateAfterCommit(HomepageCacheService.Section.BANNERS);
    }
}
