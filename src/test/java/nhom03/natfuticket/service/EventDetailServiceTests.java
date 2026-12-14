package nhom03.natfuticket.service;

import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.repository.EventRepository;
import nhom03.natfuticket.service.impl.EventDetailServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventDetailServiceTests {
    private final EventRepository repository = mock(EventRepository.class);
    private final EventDetailService service = new EventDetailServiceImpl(repository, new ObjectMapper());
    private final List<EventStatusEnum> statuses = List.of(EventStatusEnum.PUBLISHED, EventStatusEnum.COMPLETED);

    @Test
    void returns404BeforeReadingShowsOrImagesWhenEventIsNotPublic() {
        // Kiểm tra: trả 404 trước khi tải dữ liệu sự kiện chưa công khai.
        when(repository.findDetailBySlug("missing", statuses)).thenReturn(Optional.empty());
        var error = assertThrows(ResponseStatusException.class, () -> service.getDetail("missing"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals("Không tìm thấy sự kiện.", error.getReason());
        verify(repository).findDetailBySlug("missing", statuses);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void groupsTicketsByShowAndPreservesQueryOrderInsteadOfSortingById() {
        // Kiểm tra: gom loại vé theo suất diễn và giữ thứ tự truy vấn.
        mockEvent();
        var rows = List.of(
                ticket(30L, 5L, 100, 20), ticket(30L, 6L, 50, 50), ticket(10L, 7L, 300, 0)
        );
        when(repository.findDetailShows(1L, ShowStatusEnum.CANCELLED)).thenReturn(rows);
        var response = service.getDetail("concert");
        assertEquals(List.of(30L, 10L), response.shows().stream().map(s -> s.id()).toList());
        assertEquals(List.of(5L, 6L), response.shows().getFirst().ticketTypes().stream().map(t -> t.id()).toList());
        assertEquals(80, response.shows().getFirst().ticketTypes().getFirst().remainingQuantity());
        assertEquals(0, response.shows().getFirst().ticketTypes().get(1).remainingQuantity());
        assertEquals(7L, response.shows().get(1).ticketTypes().getFirst().id());
    }

    @Test
    void retainsShowsWithoutTicketTypesAndAllowsMissingAvatar() {
        // Kiểm tra: giữ suất diễn chưa có loại vé và cho phép avatar rỗng.
        mockEvent();
        var show = mock(EventRepository.ShowTicketRow.class);
        when(show.getShowId()).thenReturn(9L);
        when(show.getTicketTypeId()).thenReturn(null);
        when(repository.findDetailShows(1L, ShowStatusEnum.CANCELLED)).thenReturn(List.of(show));
        var response = service.getDetail("concert");
        assertEquals(1, response.shows().size());
        assertTrue(response.shows().getFirst().ticketTypes().isEmpty());
        assertNull(response.organizer().avatarUrl());
    }

    @Test
    void attachesZonesToTheirTicketAndIgnoresZonesForOtherImages() {
        // Kiểm tra: mỗi vùng chỉ xuất hiện ở đúng loại vé và ảnh sơ đồ.
        mockEvent();
        var image = mock(EventRepository.ImageRow.class);
        when(image.getId()).thenReturn(8L);
        when(image.getType()).thenReturn(ImageTypeEnum.SEAT_MAP);
        when(repository.findDetailImages(1L, List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION)))
                .thenReturn(List.of(image));
        var vip = ticket(30L, 5L, 100, 20);
        when(vip.getColorCode()).thenReturn("#A93624");
        var general = ticket(10L, 7L, 100, 0);
        var savedZones = List.of(zone(1L, 8L, 5L), zone(2L, 9L, 7L));
        when(repository.findDetailShows(1L, ShowStatusEnum.CANCELLED))
                .thenReturn(List.of(vip, general));
        when(repository.findDetailMapZones(1L)).thenReturn(savedZones);

        var shows = service.getDetail("concert").shows();
        var mappedTicket = shows.getFirst().ticketTypes().getFirst();
        assertEquals("#A93624", mappedTicket.colorCode());
        assertEquals(List.of(1L), mappedTicket.zones().stream().map(zone -> zone.id()).toList());
        assertEquals(8L, mappedTicket.zones().getFirst().mapImageId());
        assertEquals(25, mappedTicket.zones().getFirst().shape().path("points").get(0).path("x").asInt());
        assertTrue(shows.get(1).ticketTypes().getFirst().zones().isEmpty());
    }

    private EventRepository.MapZoneRow zone(long id, long imageId, long ticketId) {
        var zone = mock(EventRepository.MapZoneRow.class);
        when(zone.getId()).thenReturn(id);
        when(zone.getMapImageId()).thenReturn(imageId);
        when(zone.getTicketTypeId()).thenReturn(ticketId);
        when(zone.getShape()).thenReturn("{\"type\":\"polygon\",\"points\":[{\"x\":25,\"y\":15}]}");
        return zone;
    }

    @Test
    void returnsMetadataAndImagesWhenThereAreNoVisibleShows() {
        // Kiểm tra: trả thông tin và ảnh khi chưa có suất diễn hiển thị.
        mockEvent();
        var image = mock(EventRepository.ImageRow.class);
        when(image.getId()).thenReturn(3L);
        when(image.getUrl()).thenReturn("https://res.cloudinary.com/demo/image/upload/sample.jpg");
        when(image.getType()).thenReturn(ImageTypeEnum.GALLERY);
        when(repository.findDetailImages(1L, List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION))).thenReturn(List.of(image));
        var response = service.getDetail("concert");
        assertEquals("Concert", response.title());
        assertEquals(EventStatusEnum.PUBLISHED, response.status());
        assertTrue(response.shows().isEmpty());
        assertEquals(ImageTypeEnum.GALLERY, response.images().getFirst().type());
        verify(repository).findDetailImages(1L, List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION));
    }

    private EventRepository.EventDetailRow mockEvent() {
        var event = mock(EventRepository.EventDetailRow.class);
        when(event.getId()).thenReturn(1L);
        when(event.getDescriptionImageId()).thenReturn(null);
        when(event.getTitle()).thenReturn("Concert");
        when(event.getStatus()).thenReturn(EventStatusEnum.PUBLISHED);
        when(repository.findDetailBySlug("concert", statuses)).thenReturn(Optional.of(event));
        when(repository.findDetailShows(1L, ShowStatusEnum.CANCELLED)).thenReturn(List.of());
        when(repository.findDetailImages(1L, List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION))).thenReturn(List.of());
        return event;
    }

    @Test
    void mapsOneIntroductionImageSeparatelyFromOtherImages() {
        // Kiểm tra: tách ảnh giới thiệu khỏi các loại ảnh khác.
        var event = mockEvent();
        when(event.getDescriptionImageId()).thenReturn(22L);
        when(event.getDescriptionImageUrl()).thenReturn("https://res.cloudinary.com/demo/image/upload/sample.jpg");
        when(event.getDescriptionImageType()).thenReturn(ImageTypeEnum.INTRODUCTION);

        var response = service.getDetail("concert");

        assertEquals(22L, response.description().id());
        assertEquals(ImageTypeEnum.INTRODUCTION, response.description().type());
        assertTrue(response.images().isEmpty());
        verify(repository).findDetailImages(1L, List.of(ImageTypeEnum.AVATAR, ImageTypeEnum.INTRODUCTION));
    }

    private EventRepository.ShowTicketRow ticket(Long showId, Long ticketId, int total, int sold) {
        var row = mock(EventRepository.ShowTicketRow.class);
        when(row.getShowId()).thenReturn(showId);
        when(row.getTicketTypeId()).thenReturn(ticketId);
        when(row.getPrice()).thenReturn(BigDecimal.ZERO);
        when(row.getTotalQuantity()).thenReturn(total);
        when(row.getSoldQuantity()).thenReturn(sold);
        when(row.getMaxPerOrder()).thenReturn(4);
        return row;
    }
}
