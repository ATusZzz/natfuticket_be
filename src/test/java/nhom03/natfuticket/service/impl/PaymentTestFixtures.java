package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.entity.*;
import nhom03.natfuticket.enums.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;


final class PaymentTestFixtures {
    private PaymentTestFixtures() {}

    static Booking booking() {
        Event event = new Event();
        event.setStatus(EventStatusEnum.PUBLISHED);
        event.setTitle("NATFU Test");
        Venue venue = new Venue();
        venue.setName("Nhà hát");
        venue.setAddress("Địa chỉ test");
        Show show = new Show();
        show.setEvent(event);
        show.setVenue(venue);
        show.setStatus(ShowStatusEnum.SCHEDULED);
        show.setShowName("Suất 1");
        show.setStartTime(Instant.now().plusSeconds(3600));
        show.setEndTime(Instant.now().plusSeconds(7200));
        TicketType type = new TicketType();
        type.setShow(show);
        type.setName("Vé thường");
        Booking b = new Booking();
        b.setBookingId(7L);
        b.setBookingCode("NATFU-TEST");
        b.setPaymentCode("NATFU000000000007");
        b.setStatus(BookingStatusEnum.PENDING);
        b.setExpiresAt(Instant.now().plusSeconds(900));
        b.setTotalAmount(new BigDecimal("105000"));
        b.setContactName("Người mua");
        b.setContactEmail("buyer@example.invalid");
        b.setContactPhone("0901234567");
        BookingDetail d = new BookingDetail();
        d.setBookingDetailId(11L);
        d.setBooking(b);
        d.setTicketType(type);
        d.setQuantity(2);
        d.setUnitPrice(new BigDecimal("50000"));
        b.setDetails(List.of(d));
        return b;
    }

    static Ticket ticket() {
        Booking b = booking();
        BookingDetail d = b.getDetails().getFirst();
        Ticket t = new Ticket();
        t.setTicketCode("NFT-TEST");
        t.setQrTokenHash("a".repeat(64));
        t.setBookingDetail(d);
        t.setTicketType(d.getTicketType());
        t.setShow(d.getTicketType().getShow());
        t.setHolderName(b.getContactName());
        t.setHolderEmail(b.getContactEmail());
        t.setHolderPhone(b.getContactPhone());
        return t;
    }
}
