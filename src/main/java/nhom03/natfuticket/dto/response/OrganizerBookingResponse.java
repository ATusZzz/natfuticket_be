package nhom03.natfuticket.dto.response;
import java.math.BigDecimal; import java.time.Instant; import java.util.List;
public record OrganizerBookingResponse(List<Item> items, long totalElements, int totalPages, int page, int size) {
 public record Item(Long bookingId,String bookingCode,String contactName,String contactEmail,String contactPhone,Instant bookingDate,String status,BigDecimal totalAmount,long ticketQuantity,String ticketTypes,List<TicketLine> ticketLines) {}
 public record TicketLine(Long ticketTypeId,String name,int quantity,String showName) {}
}
