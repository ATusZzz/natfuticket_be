package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.response.ErrorResponse;

import nhom03.natfuticket.dto.request.AdminSettingsRequest;
import nhom03.natfuticket.dto.response.AdminSettingsResponse;
import nhom03.natfuticket.dto.response.PlatformConfigResponse;
import nhom03.natfuticket.entity.SystemSettings;
import nhom03.natfuticket.repository.SystemSettingsRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.SystemSettingsService;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SystemSettingsServiceImpl implements SystemSettingsService {
    private final SystemSettingsRepository repository;
    private final AdminAuditService audit;

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public AdminSettingsResponse get() {
        return response(repository.findById(1L).orElseThrow(() -> missing()));
    }

    @Override
    public PlatformConfigResponse publicConfig() {
        var s = repository.findById(1L).orElseThrow(() -> missing());
        return new PlatformConfigResponse(
                s.getTicketHoldMinutes(),
                s.getMaxTicketsPerOrder(),
                s.getPlatformFeePercent(),
                s.getEnableRefunds(),
                s.getRefundDeadlineHours(),
                s.getPlatformName(),
                s.getSupportEmail(),
                s.getSupportPhone(),
                s.getMaintenanceMode());
    }

    @Override
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public AdminSettingsResponse update(AdminSettingsRequest request, Long actorId) {
        SystemSettings settings = repository.findForUpdate().orElseThrow(() -> missing());
        if (!settings.getVersion().equals(request.version())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cấu hình đã được người khác cập nhật. Vui lòng tải lại trước khi lưu.");
        }
        String before = response(settings).toString();
        settings.setTicketHoldMinutes(request.ticketHoldMinutes());
        settings.setMaxTicketsPerOrder(request.maxTicketsPerOrder());
        settings.setPlatformFeePercent(request.platformFeePercent());
        settings.setEnableRefunds(request.enableRefunds());
        settings.setRefundDeadlineHours(request.refundDeadlineHours());
        settings.setPlatformName(request.platformName().strip());
        settings.setSupportEmail(request.supportEmail().strip());
        settings.setSupportPhone(request.supportPhone().strip());
        settings.setMaintenanceMode(request.maintenanceMode());
        repository.saveAndFlush(settings);
        audit.record(
                actorId,
                "SETTINGS",
                1L,
                "UPDATE_SETTINGS",
                request.reason(),
                before,
                response(settings).toString());
        return response(settings);
    }

    private ResponseStatusException missing() {
        log.warn("Chưa khởi tạo cấu hình hệ thống");
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                ErrorResponse.TECHNICAL_ERROR_MESSAGE);
    }

    private AdminSettingsResponse response(SystemSettings s) {
        return new AdminSettingsResponse(
                s.getVersion(),
                s.getTicketHoldMinutes(),
                s.getMaxTicketsPerOrder(),
                s.getPlatformFeePercent(),
                s.getEnableRefunds(),
                s.getRefundDeadlineHours(),
                s.getPlatformName(),
                s.getSupportEmail(),
                s.getSupportPhone(),
                s.getMaintenanceMode(),
                s.getUpdatedAt());
    }
}
