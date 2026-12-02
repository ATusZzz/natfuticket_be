package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.dto.response.CancelEventResponse;
import nhom03.natfuticket.dto.response.CreateEventResponse;
import nhom03.natfuticket.dto.response.OrganizerEventResponse;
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
import nhom03.natfuticket.enums.EventStatusEnum;

import java.util.List;
import java.time.LocalDate;

public interface EventService {
    CreateEventResponse createEvent(CreateEventRequest request, Long organizerUserId);

    /** Cập nhật sự kiện đang ở trạng thái DRAFT của chính organizer. */
    CreateEventResponse updateEvent(Long eventId, CreateEventRequest request, Long organizerUserId);

    /** UC[23] Truy vấn danh sách sự kiện thuộc quyền quản lý của Organizer (có lọc theo trạng thái). */
    List<OrganizerEventResponse> getOrganizerEvents(Long organizerUserId, EventStatusEnum status);

    /** UC[24] Displays issued, sold, active-held and available tickets by show/type. */
    TicketQuantityResponse getTicketQuantities(Long eventId, Long organizerUserId);

    /** UC[25] Displays ticket sales state and progress for each ticket type. */
    TicketSalesStatusResponse getTicketSalesStatuses(Long eventId, Long organizerUserId);

    /** UC[27] Ticket revenue from successful payments, grouped by show and ticket type. */
    EventRevenueResponse getEventRevenue(Long eventId, Long organizerUserId);
    EventStatisticsResponse getEventStatistics(Long eventId, Long organizerUserId, LocalDate from, LocalDate to);
    OrganizerBookingResponse getEventBookings(Long eventId, Long organizerUserId, String keyword, String status, Long ticketTypeId, int page, int size);
    OrganizerBookingDetailResponse getEventBookingDetail(Long eventId, Long organizerUserId, Long bookingId);
    CreateStaffResponse createStaff(Long eventId, Long organizerUserId, CreateStaffRequest request);
    List<StaffAccountResponse> getEventStaff(Long eventId, Long organizerUserId);
    void deactivateStaff(Long eventId, Long accountId, Long organizerUserId);
    void resetStaffPassword(Long eventId, Long accountId, Long organizerUserId, ResetStaffPasswordRequest request);
    CheckInProgressResponse getCheckInProgress(Long eventId, Long organizerUserId);

    /** UC[34] Hủy sự kiện thuộc quyền quản lý của Organizer. */
    CancelEventResponse cancelEvent(Long eventId, CancelEventRequest request, Long organizerUserId);
}
