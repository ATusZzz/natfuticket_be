package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminSettingsRequest;
import nhom03.natfuticket.dto.response.AdminSettingsResponse;
import nhom03.natfuticket.dto.response.PlatformConfigResponse;

public interface SystemSettingsService {
    AdminSettingsResponse get();

    PlatformConfigResponse publicConfig();

    AdminSettingsResponse update(AdminSettingsRequest request, Long actorId);
}
