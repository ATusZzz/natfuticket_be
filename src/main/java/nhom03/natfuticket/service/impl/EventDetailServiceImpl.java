package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.EventDetailResponse;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.EventDetailService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventDetailServiceImpl implements EventDetailService {

    private final EventRepository eventRepository;

    @Override
    @Transactional(readOnly = true)
    public EventDetailResponse getDetail(String slug) {
        var event = eventRepository.findDetailBySlug(
                slug, List.of(EventStatusEnum.PUBLISHED, EventStatusEnum.COMPLETED)
        ).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Không tìm thấy sự kiện."
        ));

        // Gom vé theo từng suất diễn, giữ thứ tự thời gian từ query.
        var shows = eventRepository.findDetailShows(event.getId(), ShowStatusEnum.CANCELLED)
                .stream()
                .collect(Collectors.groupingBy(
                        EventRepository.ShowTicketRow::getShowId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ))
                .values().stream()
                .map(this::toShow)
                .toList();

        var description = event.getDescriptionImageId() == null
                ? null
                : new EventDetailResponse.ImageInfo(
                        event.getDescriptionImageId(), event.getDescriptionImageUrl(),
                        event.getDescriptionImageType()
                );

        var images = eventRepository.findDetailImages(
                        event.getId(), List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION)
                )
                .stream()
                .map(image -> new EventDetailResponse.ImageInfo(
                        image.getId(), image.getUrl(), image.getType()
                ))
                .toList();

        return new EventDetailResponse(
                event.getId(), event.getSlug(), event.getTitle(), description,
                event.getThumbnailUrl(), event.getStartDate(), event.getEndDate(), event.getStatus(),
                new EventDetailResponse.CategoryInfo(
                        event.getCategoryId(), event.getCategorySlug(), event.getCategoryName()
                ),
                new EventDetailResponse.OrganizerInfo(
                        event.getOrganizerId(), event.getOrganizerName(), event.getOrganizerAvatarUrl()
                ),
                images, shows
        );
    }

    private EventDetailResponse.ShowInfo toShow(List<EventRepository.ShowTicketRow> rows) {
        var show = rows.getFirst();
        var ticketTypes = rows.stream()
                // LEFT JOIN vẫn trả về suất diễn chưa có loại vé.
                .filter(row -> row.getTicketTypeId() != null)
                .map(row -> new EventDetailResponse.TicketTypeInfo(
                        row.getTicketTypeId(), row.getTicketName(), row.getTicketDescription(),
                        row.getPrice(), Math.max(0, row.getTotalQuantity() - row.getSoldQuantity() - (row.getReservedQuantity() == null ? 0 : row.getReservedQuantity())),
                        row.getMaxPerOrder(), row.getSaleStartAt(), row.getSaleEndAt()
                ))
                .toList();

        return new EventDetailResponse.ShowInfo(
                show.getShowId(), show.getShowName(), show.getStartTime(), show.getEndTime(),
                show.getShowStatus(),
                new EventDetailResponse.VenueInfo(
                        show.getVenueId(), show.getVenueName(), show.getAddress(), show.getCity(),
                        show.getLatitude(), show.getLongitude()
                ),
                ticketTypes
        );
    }
}
