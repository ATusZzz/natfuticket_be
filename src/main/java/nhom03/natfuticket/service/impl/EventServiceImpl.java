package nhom03.natfuticket.service.impl;

import lombok.Setter;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.request.CancelEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.ShowRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.TicketTypeRequest;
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
import nhom03.natfuticket.entity.Category;
import nhom03.natfuticket.entity.Account;
import nhom03.natfuticket.entity.StaffAssignment;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.entity.Image;
import nhom03.natfuticket.entity.Show;
import nhom03.natfuticket.entity.TicketType;
import nhom03.natfuticket.entity.User;
import nhom03.natfuticket.entity.Venue;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.PayoutStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.repository.CategoryRepository;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.repository.EventPaymentInfoRepository;
import nhom03.natfuticket.repository.PayoutRepository;
import nhom03.natfuticket.repository.StaffAssignmentRepository;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.repository.ImageRepository;
import nhom03.natfuticket.repository.ShowRepository;
import nhom03.natfuticket.repository.ShowRepository.EventLastShowEndRow;
import nhom03.natfuticket.repository.ShowRepository.OrganizerShowSummaryRow;
import nhom03.natfuticket.repository.TicketTypeQuantityRow;
import nhom03.natfuticket.repository.TicketTypeRepository;
import nhom03.natfuticket.repository.OrganizerRevenueRepository;
import nhom03.natfuticket.repository.OrganizerRevenueRow;
import nhom03.natfuticket.repository.SystemSettingsRepository;
import nhom03.natfuticket.repository.OrganizerStatisticsRepository;
import nhom03.natfuticket.repository.OrganizerBookingRepository;
import nhom03.natfuticket.repository.UserRepository;
import nhom03.natfuticket.repository.VenueRepository;
import nhom03.natfuticket.service.EventCompletionRules;
import nhom03.natfuticket.service.EventService;
import nhom03.natfuticket.service.EventRefundService;
import nhom03.natfuticket.util.SlugUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;

@Slf4j
@Service
@RequiredArgsConstructor
public class EventServiceImpl implements EventService {
    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;


    private static final int SLUG_RETRIES = 5;

    private final EventRepository eventRepository;
    private final CategoryRepository categoryRepository;
    private final VenueRepository venueRepository;
    private final ShowRepository showRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final UserRepository userRepository;
    private final ImageRepository imageRepository;
    private final OrganizerRevenueRepository organizerRevenueRepository;
    private final SystemSettingsRepository systemSettingsRepository;
    private final OrganizerStatisticsRepository organizerStatisticsRepository;
    private final OrganizerBookingRepository organizerBookingRepository;
    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final StaffAssignmentRepository staffAssignmentRepository;
    private final EventPaymentInfoRepository eventPaymentInfoRepository;
    private final PayoutRepository payoutRepository;
    private final EventRefundService eventRefunds;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public CreateEventResponse createEvent(CreateEventRequest request, Long organizerUserId) {
        boolean submit = "PENDING_REVIEW".equals(request.status());

        User organizer = userRepository.findById(organizerUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy thông tin người dùng."));

        Category category = categoryRepository.findByCategoryIdAndIsActiveTrue(request.categoryId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Danh mục không tồn tại hoặc không còn hoạt động."));

        // Exception Flow [21]/[22]: kiểm tra đầy đủ trước khi gửi kiểm duyệt
        validateImageUrls(request.description(), request.thumbnailUrl(), request.bannerUrl(), request.seatingMapUrl());
        if (submit) {
            validateForSubmit(request);
        } else {
            validateShowTimes(request.shows());
        }
        validateOrderLimit(request.shows());

        Venue venue = venueRepository.save(buildVenue(request));

        Event event = new Event();
        event.setOrganizer(organizer);
        event.setCategory(category);
        event.setTitle(request.title().trim());
        event.setThumbnailUrl(blankToNull(request.thumbnailUrl()));
        event.setStatus(submit ? EventStatusEnum.PENDING_REVIEW : EventStatusEnum.DRAFT);

        List<ShowRequest> shows = request.shows() == null ? List.of() : request.shows();
        if (!shows.isEmpty()) {
            event.setStartDate(Collections.min(shows.stream().map(ShowRequest::startTime).toList()));
            event.setEndDate(Collections.max(shows.stream().map(ShowRequest::endTime).toList()));
        }
        event = saveWithUniqueSlug(event, request.title());
        Image descriptionImage = saveImage(event, request.description(), ImageTypeEnum.INTRODUCTION);
        if (descriptionImage != null) {
            event.setDescription(descriptionImage);
            event = eventRepository.saveAndFlush(event);
        }
        saveImage(event, request.thumbnailUrl(), ImageTypeEnum.POSTER);
        saveImage(event, request.bannerUrl(), ImageTypeEnum.BANNER);
        Image seatingMap = saveImage(event, request.seatingMapUrl(), ImageTypeEnum.SEAT_MAP);

        saveShowsAndTickets(event, venue, shows, seatingMap);

        log.info("Tạo sự kiện eventId={} status={} organizerUserId={}",
                event.getEventId(), event.getStatus(), organizerUserId);

        return new CreateEventResponse(
                event.getEventId(),
                event.getSlug(),
                event.getStatus().name(),
                submit
                        ? "Sự kiện đã được gửi kiểm duyệt. Admin sẽ xem xét trong thời gian sớm nhất."
                        : "Đã lưu bản nháp thành công."
        );
    }

    @Override
    @Transactional
    public CreateEventResponse updateEvent(Long eventId, CreateEventRequest request, Long organizerUserId) {
        boolean submit = "PENDING_REVIEW".equals(request.status());

        Event current = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!current.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền sửa sự kiện này.");
        }
        if (current.getStatus() != EventStatusEnum.DRAFT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Chỉ có thể chỉnh sửa sự kiện ở trạng thái bản nháp.");
        }

        Category category = categoryRepository.findByCategoryIdAndIsActiveTrue(request.categoryId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Danh mục không tồn tại hoặc không còn hoạt động."));

        validateImageUrls(request.description(), request.thumbnailUrl(), request.bannerUrl(), request.seatingMapUrl());
        if (submit) {
            validateForSubmit(request);
        } else {
            validateShowTimes(request.shows());
        }
        validateOrderLimit(request.shows());

        // Bản nháp chưa phát sinh giao dịch nên có thể thay toàn bộ suất diễn, loại vé và ảnh.
        // Gỡ liên kết description_image_id trước khi xóa ảnh để không vi phạm khóa ngoại.
        if (current.getDescription() != null) {
            current.setDescription(null);
            eventRepository.saveAndFlush(current);
        }
        List<Long> venueIds = showRepository.findVenueIdsByEventId(eventId);
        ticketTypeRepository.deleteZonesByEventId(eventId);
        ticketTypeRepository.deleteAllByEventId(eventId);
        showRepository.deleteAllByEventId(eventId);
        imageRepository.deleteAllByEventId(eventId);

        Venue venue = venueIds.isEmpty() ? new Venue() : venueRepository.findById(venueIds.get(0)).orElseGet(Venue::new);
        applyVenue(venue, request);
        venue = venueRepository.save(venue);

        Event event = eventRepository.findById(eventId).orElseThrow();
        event.setCategory(category);
        event.setTitle(request.title().trim());
        event.setThumbnailUrl(blankToNull(request.thumbnailUrl()));
        event.setStatus(submit ? EventStatusEnum.PENDING_REVIEW : EventStatusEnum.DRAFT);

        List<ShowRequest> shows = request.shows() == null ? List.of() : request.shows();
        event.setStartDate(shows.isEmpty() ? null
                : Collections.min(shows.stream().map(ShowRequest::startTime).toList()));
        event.setEndDate(shows.isEmpty() ? null
                : Collections.max(shows.stream().map(ShowRequest::endTime).toList()));
        event = eventRepository.saveAndFlush(event);

        Image descriptionImage = saveImage(event, request.description(), ImageTypeEnum.INTRODUCTION);
        event.setDescription(descriptionImage);
        event = eventRepository.saveAndFlush(event);

        saveImage(event, request.thumbnailUrl(), ImageTypeEnum.POSTER);
        saveImage(event, request.bannerUrl(), ImageTypeEnum.BANNER);
        Image seatingMap = saveImage(event, request.seatingMapUrl(), ImageTypeEnum.SEAT_MAP);
        saveShowsAndTickets(event, venue, shows, seatingMap);

        log.info("Cập nhật sự kiện eventId={} status={} organizerUserId={}",
                event.getEventId(), event.getStatus(), organizerUserId);

        return new CreateEventResponse(
                event.getEventId(),
                event.getSlug(),
                event.getStatus().name(),
                submit
                        ? "Sự kiện đã được gửi kiểm duyệt. Admin sẽ xem xét trong thời gian sớm nhất."
                        : "Đã cập nhật bản nháp thành công."
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganizerEventResponse> getOrganizerEvents(Long organizerUserId, EventStatusEnum status) {
        var events = eventRepository.findByOrganizerAndStatus(organizerUserId, status);
        if (events.isEmpty()) {
            return List.of();
        }

        List<Long> eventIds = events.stream().map(EventRepository.OrganizerEventRow::getEventId).toList();
        List<OrganizerShowSummaryRow> summaries = showRepository.findSummariesByEventIds(eventIds);

        Map<Long, List<OrganizerShowSummaryRow>> showsByEvent = new HashMap<>();
        for (OrganizerShowSummaryRow row : summaries) {
            showsByEvent.computeIfAbsent(row.getEventId(), ignored -> new ArrayList<>()).add(row);
        }

        Map<Long, Instant> lastActiveShowEndByEvent = new HashMap<>();
        for (EventLastShowEndRow row : showRepository.findLastActiveShowEndTimes(eventIds)) {
            lastActiveShowEndByEvent.put(row.getEventId(), row.getEndedAt());
        }
        Set<Long> eventsWithValidPaymentInfo = new HashSet<>(
                eventPaymentInfoRepository.findEventIdsWithValidPaymentInfo(eventIds));

        Instant now = Instant.now();
        List<OrganizerEventResponse> responses = new ArrayList<>(events.size());
        for (var event : events) {
            List<OrganizerShowSummaryRow> eventShows = showsByEvent.getOrDefault(event.getEventId(), List.of());
            String venueName = eventShows.isEmpty() ? null : eventShows.get(0).getVenueName();
            String city = eventShows.isEmpty() ? null : eventShows.get(0).getCity();
            long totalTickets = 0;
            long soldTickets = 0;
            BigDecimal revenue = BigDecimal.ZERO;
            for (OrganizerShowSummaryRow row : eventShows) {
                totalTickets += row.getTotalTickets() == null ? 0 : row.getTotalTickets();
                soldTickets += row.getSoldTickets() == null ? 0 : row.getSoldTickets();
                if (row.getRevenue() != null) {
                    revenue = revenue.add(row.getRevenue());
                }
            }
            Instant lastActiveShowEnd = lastActiveShowEndByEvent.get(event.getEventId());
            PayoutStatusEnum payoutStatus = event.getPayoutStatus();
            boolean canCheckIn = event.getStatus() == EventStatusEnum.PUBLISHED
                    && eventShows.stream().anyMatch(show -> EventCompletionRules.canScanShow(
                            show.getShowStatus(), show.getStartTime(), show.getEndTime(), now));
            Instant nextCheckInChangeAt = event.getStatus() == EventStatusEnum.PUBLISHED
                    ? eventShows.stream().map(show -> EventCompletionRules.nextCheckInChange(
                            show.getShowStatus(), show.getStartTime(), show.getEndTime(), now))
                        .filter(java.util.Objects::nonNull).min(Instant::compareTo).orElse(null)
                    : null;
            boolean canCancel = EventCompletionRules.canCancel(event.getStatus(), lastActiveShowEnd, payoutStatus, now);
            boolean canAccessPaymentInfo =
                    EventCompletionRules.hasEffectivelyEnded(event.getStatus(), lastActiveShowEnd, now);
            boolean hasPaymentInfo = canAccessPaymentInfo && eventsWithValidPaymentInfo.contains(event.getEventId());

            responses.add(new OrganizerEventResponse(
                    event.getEventId(),
                    event.getSlug(),
                    event.getTitle(),
                    event.getThumbnailUrl(),
                    event.getStartDate(),
                    event.getEndDate(),
                    lastActiveShowEnd,
                    event.getStatus().name(),
                    event.getCategoryName(),
                    venueName,
                    city,
                    totalTickets,
                    soldTickets,
                    revenue,
                    eventShows.size(),
                    canCheckIn,
                    nextCheckInChangeAt,
                    canCancel,
                    canAccessPaymentInfo,
                    hasPaymentInfo,
                    canAccessPaymentInfo && payoutStatus != null ? payoutStatus.name() : null,
                    event.getCreatedAt(),
                    event.getUpdatedAt()
            ));
        }
        return responses;
    }

    @Override
    @Transactional(readOnly = true)
    public TicketQuantityResponse getTicketQuantities(Long eventId, Long organizerUserId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem số lượng vé của sự kiện này.");
        }

        Map<Long, List<TicketQuantityResponse.TicketTypeQuantity>> ticketTypesByShow = new HashMap<>();
        for (TicketTypeQuantityRow row : ticketTypeRepository.findTicketQuantitiesByEventId(
                eventId)) {
            long total = row.getTotalQuantity() == null ? 0 : row.getTotalQuantity();
            long sold = row.getSoldQuantity() == null ? 0 : row.getSoldQuantity();
            long held = row.getHeldQuantity() == null ? 0 : row.getHeldQuantity();
            ticketTypesByShow.computeIfAbsent(row.getShowId(), ignored -> new ArrayList<>()).add(
                    new TicketQuantityResponse.TicketTypeQuantity(
                            row.getTicketTypeId(), row.getTicketTypeName(), total, sold, held,
                            Math.max(0, total - sold - held)
                    )
            );
        }

        List<TicketQuantityResponse.ShowTicketQuantity> shows = new ArrayList<>();
        for (Show show : showRepository.findAllByEventId(eventId)) {
            shows.add(new TicketQuantityResponse.ShowTicketQuantity(
                    show.getShowId(), show.getShowName(), show.getStartTime(), show.getVenue().getName(),
                    ticketTypesByShow.getOrDefault(show.getShowId(), List.of())
            ));
        }
        return new TicketQuantityResponse(eventId, shows);
    }

    @Override
    @Transactional(readOnly = true)
    public TicketSalesStatusResponse getTicketSalesStatuses(Long eventId, Long organizerUserId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem tình trạng bán vé của sự kiện này.");
        }

        Instant now = Instant.now();
        Map<Long, List<TicketSalesStatusResponse.TicketTypeSalesStatus>> ticketTypesByShow = new HashMap<>();
        for (TicketTypeQuantityRow row : ticketTypeRepository.findTicketQuantitiesByEventId(
                eventId)) {
            long total = row.getTotalQuantity() == null ? 0 : row.getTotalQuantity();
            long sold = row.getSoldQuantity() == null ? 0 : row.getSoldQuantity();
            long remaining = Math.max(0, total - sold - (row.getHeldQuantity() == null ? 0 : row.getHeldQuantity()));
            int percentage = total == 0 ? 0 : (int) Math.min(100, Math.round(sold * 100.0 / total));
            String status = resolveTicketSalesStatus(row.getSaleStartAt(), row.getSaleEndAt(), remaining, now);
            ticketTypesByShow.computeIfAbsent(row.getShowId(), ignored -> new ArrayList<>()).add(
                    new TicketSalesStatusResponse.TicketTypeSalesStatus(
                            row.getTicketTypeId(), row.getTicketTypeName(), row.getSaleStartAt(), row.getSaleEndAt(),
                            total, sold, remaining, percentage, status
                    )
            );
        }

        List<TicketSalesStatusResponse.ShowTicketSalesStatus> shows = new ArrayList<>();
        for (Show show : showRepository.findAllByEventId(eventId)) {
            shows.add(new TicketSalesStatusResponse.ShowTicketSalesStatus(
                    show.getShowId(), show.getShowName(), show.getStartTime(), show.getEndTime(),
                    show.getStatus(), show.getVenue().getName(),
                    ticketTypesByShow.getOrDefault(show.getShowId(), List.of())
            ));
        }
        return new TicketSalesStatusResponse(eventId, event.getTitle(), event.getStatus(), event.getStartDate(), shows);
    }

    private static String resolveTicketSalesStatus(Instant saleStartAt, Instant saleEndAt, long remaining, Instant now) {
        if (saleStartAt != null && now.isBefore(saleStartAt)) return "NOT_OPEN";
        if (saleEndAt != null && !now.isBefore(saleEndAt)) return "ENDED";
        if (remaining <= 0) return "SOLD_OUT";
        return "OPEN";
    }

    @Override
    @Transactional(readOnly = true)
    public EventRevenueResponse getEventRevenue(Long eventId, Long organizerUserId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem doanh thu của sự kiện này.");
        }

        Map<Long, List<EventRevenueResponse.TicketTypeRevenue>> ticketTypesByShow = new HashMap<>();
        Map<Long, OrganizerRevenueRow> showHeaders = new LinkedHashMap<>();
        BigDecimal totalRevenue = BigDecimal.ZERO;
        for (OrganizerRevenueRow row : organizerRevenueRepository.findRevenueByEventId(eventId)) {
            BigDecimal revenue = row.getRevenue() == null ? BigDecimal.ZERO : row.getRevenue();
            totalRevenue = totalRevenue.add(revenue);
            showHeaders.putIfAbsent(row.getShowId(), row);
            ticketTypesByShow.computeIfAbsent(row.getShowId(), ignored -> new ArrayList<>()).add(
                    new EventRevenueResponse.TicketTypeRevenue(row.getTicketTypeId(), row.getTicketTypeName(), revenue)
            );
        }

        BigDecimal feePercent = systemSettingsRepository.findById(1L)
                .map(settings -> settings.getPlatformFeePercent())
                .orElse(BigDecimal.ZERO);
        BigDecimal platformFee = totalRevenue.multiply(feePercent).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal netRevenue = totalRevenue.subtract(platformFee);
        List<EventRevenueResponse.ShowRevenue> shows = new ArrayList<>();
        for (OrganizerRevenueRow header : showHeaders.values()) {
            shows.add(new EventRevenueResponse.ShowRevenue(
                    header.getShowId(), header.getShowName(), header.getVenueName(),
                    ticketTypesByShow.getOrDefault(header.getShowId(), List.of())
            ));
        }
        return new EventRevenueResponse(eventId, totalRevenue, feePercent, platformFee, netRevenue, shows);
    }

    @Override
    @Transactional(readOnly = true)
    public EventStatisticsResponse getEventStatistics(Long eventId, Long organizerUserId, LocalDate from, LocalDate to) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem thống kê của sự kiện này.");
        LocalDate endDate = to == null ? LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")) : to;
        LocalDate startDate = from == null ? endDate.minusDays(29) : from;
        if (startDate.isAfter(endDate)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant fromTime = startDate.atStartOfDay(zone).toInstant();
        Instant untilTime = endDate.plusDays(1).atStartOfDay(zone).toInstant();
        var totals = organizerStatisticsRepository.findTotals(eventId);
        long issued = totals == null || totals.getIssuedQuantity() == null ? 0 : totals.getIssuedQuantity();
        long sold = totals == null || totals.getSoldQuantity() == null ? 0 : totals.getSoldQuantity();
        long checked = totals == null || totals.getCheckedInQuantity() == null ? 0 : totals.getCheckedInQuantity();
        int checkInPercentage = sold == 0 ? 0 : (int) Math.min(100, Math.round(checked * 100.0 / sold));
        List<EventStatisticsResponse.DailySale> daily = organizerStatisticsRepository.findDailySales(eventId, fromTime, untilTime).stream().map(row -> new EventStatisticsResponse.DailySale(row.getDay(), row.getTicketsSold() == null ? 0 : row.getTicketsSold())).toList();
        List<EventStatisticsResponse.TicketBreakdown> breakdown = organizerStatisticsRepository.findTicketBreakdown(eventId).stream().map(row -> new EventStatisticsResponse.TicketBreakdown(row.getShowId(), row.getShowName(), row.getTicketTypeId(), row.getTicketTypeName(), row.getSoldQuantity() == null ? 0 : row.getSoldQuantity(), row.getCheckedInQuantity() == null ? 0 : row.getCheckedInQuantity())).toList();
        return new EventStatisticsResponse(issued, sold, checked, checkInPercentage, daily, breakdown);
    }
    @Override
    @Transactional(readOnly = true)
    public OrganizerBookingResponse getEventBookings(Long eventId, Long organizerUserId, String keyword, String status, Long ticketTypeId, int page, int size) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem đơn đặt vé của sự kiện này.");
        if (page < 0 || size < 1 || size > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thông tin phân trang không hợp lệ.");
        var result = organizerBookingRepository.search(eventId, keyword == null ? "" : keyword.trim(), status == null || status.isBlank() ? null : status, ticketTypeId, PageRequest.of(page, size));
        var ids = result.getContent().stream().map(row -> row.getBookingId()).toList();
        var linesByBooking = new HashMap<Long, List<OrganizerBookingResponse.TicketLine>>();
        if (!ids.isEmpty()) organizerBookingRepository.findTicketLines(eventId, ids).forEach(line ->
                linesByBooking.computeIfAbsent(line.getBookingId(), ignored -> new ArrayList<>()).add(
                        new OrganizerBookingResponse.TicketLine(line.getTicketTypeId(), line.getName(), line.getQuantity(), line.getShowName())));
        var items = result.getContent().stream().map(row -> new OrganizerBookingResponse.Item(row.getBookingId(), row.getBookingCode(), row.getContactName(), row.getContactEmail(), row.getContactPhone(), row.getBookingDate(), row.getBookingStatus(), row.getTotalAmount(), row.getTicketQuantity() == null ? 0 : row.getTicketQuantity(), row.getTicketTypes(), linesByBooking.getOrDefault(row.getBookingId(), List.of()))).toList();
        return new OrganizerBookingResponse(items, result.getTotalElements(), result.getTotalPages(), result.getNumber(), result.getSize());
    }
    @Override
    @Transactional(readOnly = true)
    public OrganizerBookingDetailResponse getEventBookingDetail(Long eventId, Long organizerUserId, Long bookingId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem đơn đặt vé của sự kiện này.");
        if (!organizerBookingRepository.containsBooking(eventId, bookingId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy đơn đặt vé của sự kiện này.");
        var tickets = organizerBookingRepository.findIssuedTickets(eventId, bookingId).stream().map(t -> new OrganizerBookingDetailResponse.Ticket(t.getTicketCode(), t.getTicketTypeName(), t.getStatus(), t.getCheckInTime())).toList();
        var refunds = organizerBookingRepository.findRefunds(bookingId).stream().map(r -> new OrganizerBookingDetailResponse.Refund(r.getRefundCode(), r.getStatus(), r.getAmount(), r.getReason(), r.getCompletedAt())).toList();
        return new OrganizerBookingDetailResponse(organizerBookingRepository.findPaymentMethod(bookingId).orElse(null), tickets, refunds);
    }
    @Override
    @Transactional
    public CreateStaffResponse createStaff(Long eventId, Long organizerUserId, CreateStaffRequest request) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền tạo nhân viên cho sự kiện này.");
        String email = request.email().trim().toLowerCase();
        if (accountRepository.existsByEmailIgnoreCase(email)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email này đã được sử dụng. Vui lòng dùng email khác.");
        Account account = new Account(); account.setEmail(email); account.setPasswordHash(passwordEncoder.encode(request.password())); account.setRole(RoleEnum.STAFF); account.setIsActive(true); account.setIsEmailVerified(true);
        account = accountRepository.save(account);
        User staff = new User(); staff.setAccount(account); staff.setFullName(request.fullName().trim()); staff.setPhone(request.phone().trim()); staff = userRepository.save(staff);
        StaffAssignment assignment = new StaffAssignment(); assignment.setEvent(event); assignment.setAccount(account); staffAssignmentRepository.save(assignment);
        return new CreateStaffResponse(account.getAccountId(), staff.getUserId(), staff.getFullName(), account.getEmail(), "Đã tạo tài khoản nhân viên thành công.");
    }
    @Override @Transactional(readOnly = true)
    public List<StaffAccountResponse> getEventStaff(Long eventId, Long organizerUserId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền xem nhân viên của sự kiện này.");
        return staffAssignmentRepository.findByEventId(eventId).stream().map(a -> new StaffAccountResponse(a.getAccount().getAccountId(), a.getAccount().getUser().getUserId(), a.getAccount().getUser().getFullName(), a.getAccount().getEmail(), a.getAccount().getUser().getPhone(), Boolean.TRUE.equals(a.getAccount().getIsActive()))).toList();
    }
    @Override @Transactional
    public void deactivateStaff(Long eventId, Long accountId, Long organizerUserId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền vô hiệu hóa nhân viên của sự kiện này.");
        staffAssignmentRepository.findByEvent_EventIdAndAccount_AccountId(eventId, accountId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nhân viên không thuộc sự kiện này."));
        Account account = accountRepository.findById(accountId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản nhân viên."));
        if (account.getRole() != RoleEnum.STAFF) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tài khoản được chọn không phải nhân viên.");
        account.setIsActive(false); account.setSessionVersion(account.getSessionVersion() + 1); accountRepository.save(account);
    }
    @Override @Transactional
    public void resetStaffPassword(Long eventId, Long accountId, Long organizerUserId, ResetStaffPasswordRequest request) {
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Xác nhận mật khẩu chưa khớp.");
        }
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền đặt lại mật khẩu nhân viên của sự kiện này.");
        }
        staffAssignmentRepository.findByEvent_EventIdAndAccount_AccountId(eventId, accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Nhân viên không thuộc sự kiện này."));
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản nhân viên."));
        if (account.getRole() != RoleEnum.STAFF) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tài khoản được chọn không phải nhân viên.");
        }
        account.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        account.setSessionVersion(account.getSessionVersion() + 1);
        accountRepository.save(account);
    }
    @Override @Transactional(readOnly=true)
    public CheckInProgressResponse getCheckInProgress(Long eventId, Long organizerUserId) {
        Event event=eventRepository.findById(eventId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy sự kiện."));
        if(!event.getOrganizer().getUserId().equals(organizerUserId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Bạn không có quyền xem tiến độ soát vé của sự kiện này.");
        var totals = organizerStatisticsRepository.findCheckInTotals(eventId);
        return CheckInProgressResponse.of(totals.getValidTickets(), totals.getCheckedInTickets());
    }

    @Override
    @Transactional
    public CancelEventResponse cancelEvent(Long eventId, CancelEventRequest request, Long organizerUserId) {
        // Lock events row first to serialize cleanly against EventCompletionJob and concurrent cancellations.
        eventRepository.lockEventForUpdate(eventId);
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."));

        // Exception Flow +4: Nếu sự kiện không thuộc Organizer, hệ thống từ chối yêu cầu.
        if (!event.getOrganizer().getUserId().equals(organizerUserId)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Bạn không có quyền hủy sự kiện không thuộc quyền quản lý của mình.");
        }

        // Exception Flow +4: Nếu sự kiện đã COMPLETED/CANCELLED, hệ thống từ chối yêu cầu.
        if (event.getStatus() == EventStatusEnum.COMPLETED || event.getStatus() == EventStatusEnum.CANCELLED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Không thể hủy sự kiện đã kết thúc (COMPLETED) hoặc đã bị hủy (CANCELLED).");
        }

        // Chặn hủy sự kiện đã thực sự kết thúc theo suất diễn cuối không bị hủy (kể cả khi Scheduler chưa chạy).
        if (event.getStatus() == EventStatusEnum.PUBLISHED) {
            Instant lastActiveShowEnd = showRepository.findLastActiveShowEndTime(eventId);
            if (EventCompletionRules.hasEffectivelyEnded(event.getStatus(), lastActiveShowEnd, Instant.now())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Sự kiện đã kết thúc và không thể hủy.");
            }
        }

        // Admin also locks the event before creating or changing a payout.
        if (payoutRepository.existsByEvent_EventIdAndStatusNot(eventId, PayoutStatusEnum.REJECTED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Không thể hủy sự kiện đã có phiếu đang chờ, đang xử lý hoặc đã thanh toán.");
        }

        String cleanReason = request.reason().trim();

        // Main Flow 4: Cập nhật Event = CANCELLED và ngừng mở bán.
        boolean wasPublished = event.getStatus() == EventStatusEnum.PUBLISHED;
        event.setStatus(EventStatusEnum.CANCELLED);
        event.setPaymentInfoReminderStatus("SKIPPED");
        event.setPaymentInfoReminderNextRetryAt(null);
        event.setPaymentInfoReminderClaimedAt(null);
        eventRepository.save(event);

        // Main Flow 5: Cập nhật các Show phù hợp (chưa COMPLETED / chưa CANCELLED) sang CANCELLED.
        List<Show> shows = showRepository.findAllByEventId(eventId);
        int cancelledShowsCount = 0;
        for (Show show : shows) {
            if (show.getStatus() != ShowStatusEnum.COMPLETED && show.getStatus() != ShowStatusEnum.CANCELLED) {
                show.setStatus(ShowStatusEnum.CANCELLED);
                showRepository.save(show);
                cancelledShowsCount++;
            }
        }

        // Main Flow 6: create idempotent refunds now; external SePay calls run after this transaction commits.
        int refundCount = eventRefunds.requestRefundsForCancelledEvent(eventId);
        if (wasPublished) homepageCache.publicationChanged();
        log.info(
                "Hủy sự kiện eventId={} organizerUserId={} cancelledShows={} refunds={} reason='{}'.",
                eventId,
                organizerUserId,
                cancelledShowsCount,
                refundCount,
                cleanReason);

        return new CancelEventResponse(
                event.getEventId(),
                event.getStatus().name(),
                cancelledShowsCount,
                cleanReason,
                "Đã hủy sự kiện thành công. Hệ thống đã ngừng mở bán vé, hủy các suất diễn chưa diễn ra và tạo "
                        + refundCount + " yêu cầu hoàn tiền."
        );
    }

    private void saveShowsAndTickets(Event event, Venue venue, List<ShowRequest> shows, Image seatingMap) {
        for (ShowRequest showReq : shows) {
            Show show = new Show();
            show.setEvent(event);
            show.setVenue(venue);
            show.setShowName(showReq.showName().trim());
            show.setStartTime(showReq.startTime());
            show.setEndTime(showReq.endTime());
            show = showRepository.save(show);

            if (showReq.ticketTypes() == null) continue;
            for (TicketTypeRequest ttReq : showReq.ticketTypes()) {
                TicketType tt = new TicketType();
                tt.setShow(show);
                tt.setName(ttReq.name().trim());
                tt.setDescription(blankToNull(ttReq.description()));
                tt.setColorCode(ttReq.colorCode());
                tt.setPrice(ttReq.price());
                tt.setTotalQuantity(ttReq.totalQuantity());
                tt.setSoldQuantity(0);
                tt.setMaxPerOrder(ttReq.maxPerOrder());
                tt.setSaleStartAt(ttReq.saleStartAt());
                tt.setSaleEndAt(ttReq.saleEndAt());
                tt = ticketTypeRepository.save(tt);
                if (ttReq.zones() != null && !ttReq.zones().isEmpty()) {
                    if (seatingMap == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cần có ảnh sơ đồ để lưu vùng chọn.");
                    int position = 0;
                    for (var zone : ttReq.zones()) {
                        String shape = objectMapper.writeValueAsString(Map.of("type", "polygon", "points", zone.points()));
                        ticketTypeRepository.insertZone(event.getEventId(), seatingMap.getImageId(), tt.getTicketTypeId(), shape, position++);
                    }
                }
            }
        }
    }

    // ─── Validation ──────────────────────────────────────────────────────────

    private void validateOrderLimit(List<ShowRequest> shows) {
        if (shows == null || shows.stream().noneMatch(s -> s.ticketTypes() != null && !s.ticketTypes().isEmpty())) return;
        int limit = systemSettingsRepository.findSettingsRow()
                .map(row -> row.getMaxTickets())
                .filter(value -> value > 0)
                .orElseThrow(() -> new IllegalStateException("Không đọc được giới hạn vé mỗi đơn của hệ thống."));
        for (int i = 0; i < shows.size(); i++) {
            var types = shows.get(i).ticketTypes();
            if (types == null) continue;
            for (TicketTypeRequest type : types) {
                if (type.maxPerOrder() > limit) {
                    throw new IllegalArgumentException("Suất diễn " + (i + 1) + ", loại vé " + type.name()
                            + " vượt giới hạn hệ thống. Mỗi đơn được tối đa " + limit + " vé.");
                }
            }
        }
    }

    private void validateForSubmit(CreateEventRequest request) {
        List<String> errors = new ArrayList<>();
        if (isBlank(request.description())) errors.add("Mô tả sự kiện không được để trống.");
        if (isBlank(request.thumbnailUrl())) errors.add("Ảnh bìa sự kiện không được để trống.");

        List<ShowRequest> shows = request.shows();
        if (shows == null || shows.isEmpty()) {
            errors.add("Sự kiện cần ít nhất một suất diễn.");
        } else {
            Instant now = Instant.now();
            Integer capacity = request.venue().capacity();
            for (int i = 0; i < shows.size(); i++) {
                ShowRequest show = shows.get(i);
                String p = "Suất diễn " + (i + 1) + ": ";
                if (!show.startTime().isAfter(now)) errors.add(p + "thời gian bắt đầu phải trong tương lai.");
                if (!show.endTime().isAfter(show.startTime()))
                    errors.add(p + "thời gian kết thúc phải sau thời gian bắt đầu.");

                List<TicketTypeRequest> types = show.ticketTypes();
                if (types == null || types.isEmpty()) {
                    errors.add(p + "cần ít nhất một loại vé.");
                    continue;
                }
                long total = 0;
                Set<String> names = new HashSet<>();
                for (int j = 0; j < types.size(); j++) {
                    TicketTypeRequest tt = types.get(j);
                    String tp = p + "loại vé " + (j + 1) + ": ";
                    total += tt.totalQuantity();
                    if (!names.add(tt.name().trim().toLowerCase()))
                        errors.add(tp + "tên bị trùng trong suất diễn.");
                    if (tt.maxPerOrder() > tt.totalQuantity())
                        errors.add(tp + "số vé tối đa mỗi đơn không được vượt tổng số vé.");
                    if (!tt.saleEndAt().isAfter(tt.saleStartAt()))
                        errors.add(tp + "đóng bán phải sau mở bán.");
                    if (tt.saleEndAt().isAfter(show.startTime()))
                        errors.add(tp + "đóng bán không được muộn hơn giờ bắt đầu suất diễn.");
                }
                if (capacity != null && total > capacity)
                    errors.add(p + "tổng số vé (" + total + ") vượt sức chứa địa điểm (" + capacity + ").");
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Dữ liệu không hợp lệ: " + String.join(" ", errors));
        }
    }

    /** Bản nháp vẫn phải thỏa ràng buộc của DB (end > start). */
    private void validateShowTimes(List<ShowRequest> shows) {
        if (shows == null) return;
        for (ShowRequest show : shows) {
            if (!show.endTime().isAfter(show.startTime()))
                throw new IllegalArgumentException("Thời gian kết thúc suất diễn phải sau thời gian bắt đầu.");
            if (show.ticketTypes() == null) continue;
            for (TicketTypeRequest tt : show.ticketTypes()) {
                if (!tt.saleEndAt().isAfter(tt.saleStartAt()))
                    throw new IllegalArgumentException("Thời gian đóng bán phải sau thời gian mở bán.");
                if (tt.maxPerOrder() > tt.totalQuantity())
                    throw new IllegalArgumentException("Số vé tối đa mỗi đơn không được vượt tổng số vé.");
            }
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private Venue buildVenue(CreateEventRequest request) {
        Venue venue = new Venue();
        applyVenue(venue, request);
        return venue;
    }

    private void applyVenue(Venue venue, CreateEventRequest request) {
        CreateEventRequest.VenueRequest v = request.venue();
        venue.setName(v.name().trim());
        venue.setAddress(v.address().trim());
        venue.setCity(v.city().trim());
        // DB: CHECK (capacity > 0). Nếu không nhập, suy ra từ tổng vé lớn nhất của một suất.
        venue.setCapacity(v.capacity() != null ? v.capacity() : inferCapacity(request.shows()));
    }

    private int inferCapacity(List<ShowRequest> shows) {
        long max = 1;
        if (shows != null) {
            for (ShowRequest show : shows) {
                if (show.ticketTypes() == null) continue;
                long sum = show.ticketTypes().stream().mapToLong(TicketTypeRequest::totalQuantity).sum();
                max = Math.max(max, sum);
            }
        }
        return (int) Math.min(max, Integer.MAX_VALUE);
    }

    private Event saveWithUniqueSlug(Event event, String title) {
        String base = SlugUtils.toSlug(title);
        for (int attempt = 1; attempt <= SLUG_RETRIES; attempt++) {
            event.setSlug(base + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 6));
            try {
                return eventRepository.saveAndFlush(event);
            } catch (DataIntegrityViolationException ex) {
                log.warn("Slug '{}' bị trùng (lần {}).", event.getSlug(), attempt);
                if (attempt == SLUG_RETRIES) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Không thể tạo định danh cho sự kiện. Vui lòng thử lại.");
                }
            }
        }
        throw new IllegalStateException("unreachable");
    }

    private void validateImageUrls(String... urls) {
        for (String url : urls) {
            if (isBlank(url)) continue;
            try {
                URI uri = URI.create(url.strip());
                if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                        && uri.getUserInfo() == null) continue;
            } catch (IllegalArgumentException ignored) {
                // Quy về cùng thông báo khi URL sai cú pháp hoặc sai giao thức.
            }
            throw new IllegalArgumentException("Đường dẫn ảnh sự kiện phải là URL HTTPS hợp lệ.");
        }
    }

    private Image saveImage(Event event, String url, ImageTypeEnum type) {
        if (isBlank(url)) return null;
        String clean = url.trim();
        if (clean.length() > 1024) {
            clean = clean.substring(0, 1024);
        }
        String rawName = clean.substring(clean.lastIndexOf('/') + 1);
        String safeName = SlugUtils.toSlug(rawName);
        if (safeName.length() > 80) {
            safeName = safeName.substring(0, 80);
        }
        Image image = new Image();
        image.setEvent(event);
        image.setImageUrl(clean);
        // image_public_id là UNIQUE: gắn thêm loại + id sự kiện để cùng một ảnh dùng lại không bị trùng
        image.setImagePublicId(event.getEventId() + "-" + type.name() + "-" + safeName);
        image.setType(type);
        return imageRepository.save(image);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return isBlank(s) ? null : s.trim();
    }
}
