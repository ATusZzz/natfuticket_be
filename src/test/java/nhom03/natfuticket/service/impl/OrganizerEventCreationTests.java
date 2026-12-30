package nhom03.natfuticket.service.impl;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.dto.request.CreateEventRequest;
import nhom03.natfuticket.dto.request.CreateEventRequest.*;
import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ImageTypeEnum;
import nhom03.natfuticket.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** UC 21–22: creation, draft access, submission rules and optional map zones. */
@ExtendWith(MockitoExtension.class)
class OrganizerEventCreationTests {
    @Mock SystemSettingsRepository settings;
    @Mock BookingSettingsRow limits;
    @Mock EventRepository events;
    @Mock UserRepository users;
    @Mock CategoryRepository categories;
    @Mock VenueRepository venues;
    @Mock ShowRepository shows;
    @Mock TicketTypeRepository tickets;
    @Mock ImageRepository images;
    @Mock ObjectMapper mapper;
    @InjectMocks EventServiceImpl service;
    private final Instant start = Instant.now().plus(30, ChronoUnit.DAYS);

    @BeforeEach
    void references() {
        lenient().when(settings.findSettingsRow()).thenReturn(Optional.of(limits));
        lenient().when(limits.getMaxTickets()).thenReturn(4);
        User owner = new User(); owner.setUserId(7L);
        lenient().when(users.findById(7L)).thenReturn(Optional.of(owner));
        lenient().when(categories.findByCategoryIdAndIsActiveTrue(1)).thenReturn(Optional.of(new Category()));
    }

    @Test
    void draftCanBeSavedWithoutImagesOrShows() {
        stubWrites();
        var response = service.createEvent(request("DRAFT", null, null, null, List.of(), 100), 7L);
        assertEquals("DRAFT", response.status());
        verify(shows, never()).save(any());
        verify(tickets, never()).insertZone(anyLong(), anyLong(), anyLong(), anyString(), anyInt());
        verifyNoInteractions(images);
    }

    @Test
    void uploadedBannerIsStoredAsEventBanner() {
        stubWrites();
        var request = new CreateEventRequest("Sự kiện", 1, null, null, "https://example.test/banner.png", null,
                "DRAFT", new VenueRequest("Nhà hát", "Địa chỉ", "Hà Nội", 100), List.of());
        service.createEvent(request, 7L);
        var saved = ArgumentCaptor.forClass(Image.class);
        verify(images).save(saved.capture());
        assertEquals(ImageTypeEnum.BANNER, saved.getValue().getType());
        assertEquals("https://example.test/banner.png", saved.getValue().getImageUrl());
        assertEquals(11L, saved.getValue().getEvent().getEventId());
    }

    @Test
    void validSubmissionPersistsMultipleZonesAgainstSameTicketAndMap() {
        stubWrites();
        when(mapper.writeValueAsString(any())).thenReturn("{\"type\":\"polygon\"}");
        var zones = List.of(zone(10), zone(60));
        var ticket = ticket("VIP", 100, 4, start.minus(2, ChronoUnit.DAYS), start.minus(1, ChronoUnit.DAYS), "#2459B4", zones);
        var response = service.createEvent(request("PENDING_REVIEW", "https://example.test/intro.png", "https://example.test/cover.png", "https://example.test/map.png", List.of(show(List.of(ticket))), 100), 7L);
        assertEquals("PENDING_REVIEW", response.status());
        var saved = ArgumentCaptor.forClass(TicketType.class);
        verify(tickets).save(saved.capture());
        assertEquals("#2459B4", saved.getValue().getColorCode());
        assertEquals(0, saved.getValue().getSoldQuantity());
        verify(tickets).insertZone(eq(11L), eq(44L), eq(55L), anyString(), eq(0));
        verify(tickets).insertZone(eq(11L), eq(44L), eq(55L), anyString(), eq(1));
    }

    @Test
    void eventDraftRejectsLocalBannerBeforeWriting() {
        var request = new CreateEventRequest("Sự kiện", 1, null, null, "/uploads/banner.png", null,
                "DRAFT", new VenueRequest("Nhà hát", "Địa chỉ", "Hà Nội", 100), List.of());
        assertThrows(IllegalArgumentException.class, () -> service.createEvent(request, 7L));
        verifyNoInteractions(venues, events, shows, tickets, images);
    }

    @Test
    void submitRejectsMissingRequiredFieldsBeforeWriting() {
        var invalid = request("PENDING_REVIEW", null, null, null, List.of(), 100);
        var error = assertThrows(IllegalArgumentException.class, () -> service.createEvent(invalid, 7L));
        assertTrue(error.getMessage().contains("ít nhất một suất diễn"));
        assertTrue(error.getMessage().contains("Ảnh bìa"));
        verifyNoInteractions(venues, events, shows, tickets, images);
    }

    @Test
    void submitRejectsDuplicateNamesCapacityAndInvalidSalesWindowBeforeWriting() {
        var first = ticket("VIP", 70, 4, start.minus(2, ChronoUnit.DAYS), start.minus(1, ChronoUnit.DAYS), null, null);
        var duplicate = ticket(" vip ", 40, 41, start.minus(1, ChronoUnit.DAYS), start.plusSeconds(1), null, null);
        var invalid = request("PENDING_REVIEW", "https://example.test/intro.png", "https://example.test/cover.png", null, List.of(show(List.of(first, duplicate))), 100);
        var error = assertThrows(IllegalArgumentException.class, () -> service.createEvent(invalid, 7L));
        assertTrue(error.getMessage().contains("tên bị trùng"));
        assertTrue(error.getMessage().contains("vượt sức chứa"));
        assertTrue(error.getMessage().contains("không được vượt tổng số vé"));
        assertTrue(error.getMessage().contains("không được muộn hơn"));
        verifyNoInteractions(venues, events, shows, tickets, images);
    }

    @Test
    void draftStillRejectsInvalidShowAndSalesTimes() {
        var badShow = new ShowRequest("Suất", start, start, List.of());
        assertThrows(IllegalArgumentException.class, () -> service.createEvent(request("DRAFT", null, null, null, List.of(badShow), 100), 7L));
        var badTicket = ticket("VIP", 100, 4, start, start, null, null);
        assertThrows(IllegalArgumentException.class, () -> service.createEvent(request("DRAFT", null, null, null, List.of(show(List.of(badTicket))), 100), 7L));
        verifyNoInteractions(venues, events, shows, tickets, images);
    }

    @Test
    void onlyOwnerCanEditDraftAndSubmittedEventCannotBeEdited() {
        User owner = new User(); owner.setUserId(7L);
        Event event = new Event(); event.setOrganizer(owner); event.setStatus(EventStatusEnum.DRAFT);
        when(events.findById(11L)).thenReturn(Optional.of(event));
        var request = request("DRAFT", null, null, null, List.of(), 100);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () -> service.updateEvent(11L, request, 8L)).getStatusCode());
        event.setStatus(EventStatusEnum.PENDING_REVIEW);
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class, () -> service.updateEvent(11L, request, 7L)).getStatusCode());
        verifyNoInteractions(venues, shows, tickets, images, categories);
    }

    @Test
    void platformLimitAppliesToEveryShowOnCreateAndUpdate() {
        User owner = new User(); owner.setUserId(7L);
        Event event = new Event(); event.setOrganizer(owner); event.setStatus(EventStatusEnum.DRAFT);
        when(events.findById(11L)).thenReturn(Optional.of(event));
        var valid = ticket("A", 20, 4, start.minusSeconds(300), start.minusSeconds(60), null, null);
        var over = ticket("B", 20, 5, start.minusSeconds(300), start.minusSeconds(60), null, null);
        for (String status : List.of("DRAFT", "PENDING_REVIEW")) {
            var data = request(status, "https://example.test/intro.png", "https://example.test/cover.png",
                    null, List.of(show(List.of(valid)), show(List.of(valid, over))), 100);
            var create = assertThrows(IllegalArgumentException.class, () -> service.createEvent(data, 7L));
            assertTrue(create.getMessage().contains("tối đa 4 vé"), create.getMessage());
            var update = assertThrows(IllegalArgumentException.class, () -> service.updateEvent(11L, data, 7L));
            assertEquals(create.getMessage(), update.getMessage());
        }
        verifyNoInteractions(venues, shows, tickets, images);
    }

    private void stubWrites() {
        lenient().when(venues.save(any(Venue.class))).thenAnswer(call -> call.getArgument(0));
        lenient().when(events.saveAndFlush(any(Event.class))).thenAnswer(call -> { Event e = call.getArgument(0); e.setEventId(11L); return e; });
        lenient().when(images.save(any(Image.class))).thenAnswer(call -> { Image i = call.getArgument(0); i.setImageId(44L); return i; });
        lenient().when(shows.save(any(Show.class))).thenAnswer(call -> call.getArgument(0));
        lenient().when(tickets.save(any(TicketType.class))).thenAnswer(call -> { TicketType t = call.getArgument(0); t.setTicketTypeId(55L); return t; });
    }
    private CreateEventRequest request(String status, String description, String cover, String map, List<ShowRequest> shows, int capacity) {
        return new CreateEventRequest("Sự kiện", 1, description, cover, null, map, status, new VenueRequest("Nhà hát", "Địa chỉ", "Hà Nội", capacity), shows);
    }
    private ShowRequest show(List<TicketTypeRequest> types) { return new ShowRequest("Suất", start, start.plusSeconds(3600), types); }
    private static TicketTypeRequest ticket(String name, int total, int max, Instant open, Instant close, String color, List<ZoneRequest> zones) {
        return new TicketTypeRequest(name, null, BigDecimal.TEN, total, max, open, close, color, zones);
    }
    private static ZoneRequest zone(double x) { return new ZoneRequest(List.of(new Point(x, 10.0), new Point(x + 10, 10.0), new Point(x + 10, 20.0))); }
}
