package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.EventPaymentInfoRequest;
import nhom03.natfuticket.dto.response.CancelEventResponse;
import nhom03.natfuticket.dto.response.OrganizerEventResponse;
import nhom03.natfuticket.dto.response.OrganizerPaymentInfoResponse;
import nhom03.natfuticket.dto.response.TicketQuantityResponse;
import nhom03.natfuticket.dto.response.TicketSalesStatusResponse;
import nhom03.natfuticket.dto.response.EventRevenueResponse;
import nhom03.natfuticket.dto.response.EventStatisticsResponse;
import nhom03.natfuticket.dto.response.OrganizerBookingResponse;
import nhom03.natfuticket.dto.response.OrganizerBookingDetailResponse;
import nhom03.natfuticket.dto.request.CreateStaffRequest;
import nhom03.natfuticket.dto.request.ResetStaffPasswordRequest;
import nhom03.natfuticket.dto.response.CreateStaffResponse;
import nhom03.natfuticket.dto.response.StaffAccountResponse;
import nhom03.natfuticket.dto.response.CheckInProgressResponse;
import java.time.LocalDate;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.EventService;
import nhom03.natfuticket.service.OrganizerPaymentInfoService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/organizer/events")
@RequiredArgsConstructor
public class OrganizerEventController {

    private final EventService eventService;
    private final OrganizerPaymentInfoService paymentInfoService;

    /** UC[23] Lấy danh sách sự kiện thuộc Organizer đang đăng nhập (hỗ trợ lọc theo status). */
    @GetMapping
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<List<OrganizerEventResponse>> listMyEvents(
            @RequestParam(name = "status", required = false) String status,
            Authentication authentication
    ) {
        EventStatusEnum statusEnum = null;
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status.trim())) {
            try {
                statusEnum = EventStatusEnum.valueOf(status.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Trạng thái lọc sự kiện không hợp lệ: " + status);
            }
        }
        return ResponseEntity.ok(eventService.getOrganizerEvents(currentUserId(authentication), statusEnum));
    }

    /** UC[24] Inventory is restricted to the logged-in organizer's own event. */
    @GetMapping("/{eventId}/ticket-quantity")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<TicketQuantityResponse> getTicketQuantities(
            @PathVariable Long eventId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.getTicketQuantities(eventId, currentUserId(authentication)));
    }

    /** UC[25] Sales lifecycle and progress for every configured ticket type. */
    @GetMapping("/{eventId}/ticket-sales-status")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<TicketSalesStatusResponse> getTicketSalesStatuses(
            @PathVariable Long eventId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.getTicketSalesStatuses(eventId, currentUserId(authentication)));
    }

    /** UC[27] Revenue breakdown is restricted to the organizer that owns the event. */
    @GetMapping("/{eventId}/revenue")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<EventRevenueResponse> getEventRevenue(
            @PathVariable Long eventId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.getEventRevenue(eventId, currentUserId(authentication)));
    }

    @GetMapping("/{eventId}/statistics")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<EventStatisticsResponse> getEventStatistics(@PathVariable Long eventId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            Authentication authentication) {
        return ResponseEntity.ok(eventService.getEventStatistics(eventId, currentUserId(authentication), from, to));
    }
    @GetMapping("/{eventId}/bookings")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<OrganizerBookingResponse> getEventBookings(@PathVariable Long eventId,
            @RequestParam(defaultValue = "") String keyword, @RequestParam(required = false) String status,
            @RequestParam(required = false) Long ticketTypeId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size, Authentication authentication) {
        return ResponseEntity.ok(eventService.getEventBookings(eventId, currentUserId(authentication), keyword, status, ticketTypeId, page, size));
    }
    @GetMapping("/{eventId}/bookings/{bookingId}")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<OrganizerBookingDetailResponse> getEventBookingDetail(@PathVariable Long eventId, @PathVariable Long bookingId, Authentication authentication) {
        return ResponseEntity.ok(eventService.getEventBookingDetail(eventId, currentUserId(authentication), bookingId));
    }
    @PostMapping("/{eventId}/staff")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<CreateStaffResponse> createStaff(@PathVariable Long eventId, @Valid @RequestBody CreateStaffRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(eventService.createStaff(eventId, currentUserId(authentication), request));
    }
    @GetMapping("/{eventId}/staff") @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<List<StaffAccountResponse>> getEventStaff(@PathVariable Long eventId, Authentication authentication) { return ResponseEntity.ok(eventService.getEventStaff(eventId, currentUserId(authentication))); }
    @PostMapping("/{eventId}/staff/{accountId}/deactivate") @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<Void> deactivateStaff(@PathVariable Long eventId, @PathVariable Long accountId, Authentication authentication) { eventService.deactivateStaff(eventId, accountId, currentUserId(authentication)); return ResponseEntity.noContent().build(); }
    @PostMapping("/{eventId}/staff/{accountId}/reset-password") @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<Void> resetStaffPassword(@PathVariable Long eventId, @PathVariable Long accountId, @Valid @RequestBody ResetStaffPasswordRequest request, Authentication authentication) { eventService.resetStaffPassword(eventId, accountId, currentUserId(authentication), request); return ResponseEntity.noContent().build(); }
    @GetMapping("/{eventId}/check-in-progress") @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<CheckInProgressResponse> getCheckInProgress(@PathVariable Long eventId, Authentication authentication) { return ResponseEntity.ok(eventService.getCheckInProgress(eventId, currentUserId(authentication))); }

    /** Xem thông tin nhận tiền và trạng thái đối soát của sự kiện thuộc Organizer. */
    @GetMapping("/{eventId}/payment-info")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<OrganizerPaymentInfoResponse> getPaymentInfo(
            @PathVariable Long eventId,
            Authentication authentication
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentInfoService.getPaymentInfo(eventId, currentUserId(authentication)));
    }

    /** Thêm mới hoặc cập nhật thông tin nhận tiền của sự kiện thuộc Organizer. */
    @PutMapping("/{eventId}/payment-info")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<OrganizerPaymentInfoResponse> upsertPaymentInfo(
            @PathVariable Long eventId,
            @Valid @RequestBody EventPaymentInfoRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(paymentInfoService.upsertPaymentInfo(eventId, request, currentUserId(authentication)));
    }

    /** UC[34] Hủy sự kiện thuộc quyền quản lý của Organizer. */
    @PostMapping("/{eventId}/cancel")
    @PreAuthorize("hasRole('ORGANIZER')")
    public ResponseEntity<CancelEventResponse> cancelEvent(
            @PathVariable Long eventId,
            @Valid @RequestBody CancelEventRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(eventService.cancelEvent(eventId, request, currentUserId(authentication)));
    }

    private static Long currentUserId(Authentication authentication) {
        User user = ((CustomerUserDetails) authentication.getPrincipal()).getAccount().getUser();
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản chưa có hồ sơ người dùng.");
        }
        return user.getUserId();
    }
}

