package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminBannerImageRequest;
import nhom03.natfuticket.dto.response.BannerImageResponse;

import org.springframework.core.io.Resource;

public interface BannerImageService {
    BannerImageResponse upload(AdminBannerImageRequest request);

    Resource read(String name);
}
