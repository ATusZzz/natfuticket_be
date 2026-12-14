package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminBannerRequest;
import nhom03.natfuticket.dto.response.AdminBannerResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.entity.Banner;
import nhom03.natfuticket.repository.BannerRepository;
import nhom03.natfuticket.repository.HeroBannerRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.BannerService;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BannerServiceImpl implements BannerService {
    private final BannerRepository repository;
    private final AdminAuditService audit;

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public AdminPageResponse<AdminBannerResponse> list(int page, int size) {
        if (page < 0 || page > 100000 || size < 1 || size > 50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phân trang không hợp lệ.");
        return AdminPageResponse.from(
                repository
                        .findManualBanners(HeroBannerRepository.LINK_PREFIX, PageRequest.of(page, size, Sort.by("sortOrder", "id")))
                        .map(this::response));
    }

    @Override
    public List<PublicBannerResponse> active() {
        return repository.findActive(Instant.now(), HeroBannerRepository.LINK_PREFIX, PageRequest.of(0, 20)).stream()
                .map(
                        b ->
                                new PublicBannerResponse(
                                        b.getId(), b.getTitle(), b.getImageUrl(), b.getTargetUrl()))
                .toList();
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminBannerResponse create(AdminBannerRequest request, Long actorId) {
        if (request.version() != null)
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Banner mới không có version.");
        Banner banner = new Banner();
        apply(banner, request);
        repository.saveAndFlush(banner);
        audit.record(
                actorId,
                "BANNER",
                banner.getId(),
                "CREATE_BANNER",
                request.reason(),
                null,
                response(banner).toString());
        return response(banner);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminBannerResponse update(Long id, AdminBannerRequest request, Long actorId) {
        Banner banner = locked(id, request.version());
        String before = response(banner).toString();
        apply(banner, request);
        repository.saveAndFlush(banner);
        audit.record(
                actorId,
                "BANNER",
                id,
                "UPDATE_BANNER",
                request.reason(),
                before,
                response(banner).toString());
        return response(banner);
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public void delete(Long id, Long version, String reason, Long actorId) {
        if (reason == null || reason.isBlank() || reason.length() > 500)
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Lý do xóa phải từ 1 đến 500 ký tự.");
        Banner banner = locked(id, version);
        audit.record(
                actorId, "BANNER", id, "DELETE_BANNER", reason, response(banner).toString(), null);
        repository.delete(banner);
    }

    private Banner locked(Long id, Long version) {
        Banner banner =
                repository
                        .findForUpdate(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy banner."));
        if (banner.getTargetUrl().startsWith(HeroBannerRepository.LINK_PREFIX))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hãy cập nhật sự kiện trong mục Hero Slider.");
        if (version == null || !version.equals(banner.getVersion()))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Banner đã thay đổi. Vui lòng tải lại trước khi thao tác.");
        return banner;
    }

    private void apply(Banner banner, AdminBannerRequest request) {
        if (request.targetUrl().strip().startsWith(HeroBannerRepository.LINK_PREFIX))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Liên kết này dành cho sự kiện trên Hero Slider.");
        validateUrl(request.imageUrl(), true);
        validateUrl(request.targetUrl(), false);
        if (request.startsAt() != null
                && request.endsAt() != null
                && !request.endsAt().isAfter(request.startsAt())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Ngày kết thúc phải sau ngày bắt đầu.");
        }
        banner.setTitle(request.title().strip());
        banner.setImageUrl(request.imageUrl().strip());
        banner.setTargetUrl(request.targetUrl().strip());
        banner.setEnabled(request.enabled());
        banner.setSortOrder(request.sortOrder());
        banner.setStartsAt(request.startsAt());
        banner.setEndsAt(request.endsAt());
    }

    private void validateUrl(String value, boolean image) {
        try {
            URI uri = URI.create(value.strip());
            boolean local =
                    value.startsWith("/")
                            && !value.startsWith("//")
                            && !value.contains("\\")
                            && !value.contains("\r")
                            && !value.contains("\n");
            boolean https =
                    "https".equalsIgnoreCase(uri.getScheme())
                            && uri.getHost() != null
                            && uri.getUserInfo() == null;
            if ((!local && !https) || (image && local && !value.startsWith("/api/banners/images/")))
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    image
                            ? "Ảnh phải dùng HTTPS hoặc ảnh đã tải lên hệ thống."
                            : "Liên kết phải là đường dẫn nội bộ hoặc URL HTTPS hợp lệ.");
        }
    }

    private AdminBannerResponse response(Banner b) {
        return new AdminBannerResponse(
                b.getId(),
                b.getVersion(),
                b.getTitle(),
                b.getImageUrl(),
                b.getTargetUrl(),
                b.getEnabled(),
                b.getSortOrder(),
                b.getStartsAt(),
                b.getEndsAt(),
                b.getUpdatedAt());
    }
}
