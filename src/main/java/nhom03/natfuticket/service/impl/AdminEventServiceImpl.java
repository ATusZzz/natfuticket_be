package nhom03.natfuticket.service.impl;

import lombok.Setter;
import nhom03.natfuticket.service.HomepageCacheService;
import org.springframework.beans.factory.annotation.Autowired;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminEventReviewRequest;
import nhom03.natfuticket.dto.request.AdminEventSearchRequest;
import nhom03.natfuticket.dto.response.AdminEventDetailResponse;
import nhom03.natfuticket.dto.response.AdminEventResponse;
import nhom03.natfuticket.dto.response.AdminPageResponse;
import nhom03.natfuticket.entity.Event;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.repository.AdminAuditLogRepository;
import nhom03.natfuticket.repository.AdminEventRepository;
import nhom03.natfuticket.service.AdminAuditService;
import nhom03.natfuticket.service.AdminEventService;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly = true)
public class AdminEventServiceImpl implements AdminEventService {
    @Setter(onMethod_ = @Autowired)
    private HomepageCacheService homepageCache = HomepageCacheService.DISABLED;

    private final AdminEventRepository repository;
    private final AdminAuditLogRepository history;
    private final AdminAuditService audit;

    @Override
    public AdminPageResponse<AdminEventResponse> search(AdminEventSearchRequest request) {
        Specification<Event> filter = (root, query, cb) -> cb.conjunction();
        if (request.status() != null)
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.equal(
                                            root.get("status"),
                                            EventStatusEnum.valueOf(request.status())));
        if (request.q() != null && !request.q().isBlank()) {
            String q =
                    "%"
                            + request.q()
                                    .strip()
                                    .toLowerCase(Locale.ROOT)
                                    .replace("\\", "\\\\")
                                    .replace("%", "\\%")
                                    .replace("_", "\\_")
                            + "%";
            filter = filter.and((root, query, cb) -> cb.like(cb.lower(root.get("title")), q, '\\'));
        }
        return AdminPageResponse.from(
                repository
                        .findAll(
                                filter,
                                PageRequest.of(
                                        request.page() == null ? 0 : request.page(),
                                        request.size() == null ? 10 : request.size(),
                                        Sort.by(Sort.Direction.DESC, "createdAt", "eventId")))
                        .map(this::response));
    }

    @Override
    public AdminEventDetailResponse get(Long id) {
        Event event = repository.findById(id).orElseThrow(() -> missing());
        var shows =
                event.getShows().stream()
                        .map(
                                show ->
                                        new AdminEventDetailResponse.ShowInfo(
                                                show.getShowId(),
                                                show.getShowName(),
                                                show.getStartTime(),
                                                show.getEndTime(),
                                                show.getVenue().getName(),
                                                show.getVenue().getAddress(),
                                                show.getVenue().getVenueId(),
                                                show.getVenue().getCapacity(),
                                                show.getTicketTypes().stream()
                                                        .map(
                                                                ticket ->
                                                                        new AdminEventDetailResponse
                                                                                .TicketInfo(
                                                                                ticket
                                                                                        .getTicketTypeId(),
                                                                                ticket.getName(),
                                                                                ticket.getPrice(),
                                                                                ticket
                                                                                        .getTotalQuantity(),
                                                                                ticket
                                                                                        .getSaleStartAt(),
                                                                                ticket
                                                                                        .getSaleEndAt()))
                                                        .toList()))
                        .toList();
        var logs = history.findTop50ByTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc("EVENT", id);
        var names = new HashMap<Long, String>();
        var ids = logs.stream().map(log -> log.getActorAccountId()).distinct().toList();
        if (!ids.isEmpty()) {
            history.findActors(ids).forEach(actor -> names.put(actor.getActorId(), actor.getActorName()));
        }
        var reviews =
                logs.stream()
                        .map(
                                log ->
                                        new AdminEventDetailResponse.ReviewInfo(
                                                log.getActorAccountId(),
                                                names.get(log.getActorAccountId()),
                                                log.getAfterValue(),
                                                log.getReason(),
                                                log.getCreatedAt()))
                        .toList();
        var owner = event.getOrganizer();
        var counts = new EnumMap<EventStatusEnum, Long>(EventStatusEnum.class);
        repository.countOtherEvents(owner.getUserId(), id)
                .forEach(row -> counts.put(row.getEventStatus(), row.getTotal()));
        var organizer = new AdminEventDetailResponse.OrganizerInfo(
                owner.getPhone(),
                owner.getAccount().getCreatedAt(),
                counts.getOrDefault(EventStatusEnum.COMPLETED, 0L),
                counts.getOrDefault(EventStatusEnum.CANCELLED, 0L),
                counts.getOrDefault(EventStatusEnum.REJECTED, 0L));
        return new AdminEventDetailResponse(response(event), shows, reviews, organizer);
    }

    @Override
    @Transactional
    public AdminEventResponse review(Long id, AdminEventReviewRequest request, Long actorId) {
        Event event = repository.findForUpdate(id).orElseThrow(() -> missing());
        if (event.getStatus() != EventStatusEnum.PENDING_REVIEW) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Chỉ xử lý sự kiện đang chờ duyệt. Vui lòng tải lại danh sách.");
        }
        EventStatusEnum decision = EventStatusEnum.valueOf(request.decision());
        event.setStatus(decision);
        repository.saveAndFlush(event);
        audit.record(
                actorId,
                "EVENT",
                id,
                "REVIEW_EVENT",
                request.reason(),
                "PENDING_REVIEW",
                decision.name());
        if (decision == EventStatusEnum.PUBLISHED) homepageCache.publicationChanged();
        return response(event);
    }

    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện.");
    }

    private AdminEventResponse response(Event event) {
        return new AdminEventResponse(
                event.getEventId(),
                event.getTitle(),
                event.getSlug(),
                event.getStatus(),
                event.getOrganizer().getFullName(),
                event.getOrganizer().getAccount().getEmail(),
                event.getCategory().getName(),
                event.getThumbnailUrl(),
                event.getDescription() == null ? null : event.getDescription().getImageUrl(),
                event.getStartDate(),
                event.getEndDate(),
                event.getUpdatedAt());
    }
}
