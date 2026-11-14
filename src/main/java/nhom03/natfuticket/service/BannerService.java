package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminBannerRequest;
import nhom03.natfuticket.dto.response.AdminBannerResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.dto.response.PublicBannerResponse;

import java.util.List;

public interface BannerService {
    AdminPageResponse<AdminBannerResponse> list(int page, int size);

    List<PublicBannerResponse> active();

    AdminBannerResponse create(AdminBannerRequest request, Long actorId);

    AdminBannerResponse update(Long id, AdminBannerRequest request, Long actorId);

    void delete(Long id, Long version, String reason, Long actorId);
}
