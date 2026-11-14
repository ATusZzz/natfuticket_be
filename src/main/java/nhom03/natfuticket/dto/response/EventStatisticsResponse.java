package nhom03.natfuticket.dto.response;
import java.util.List;
public record EventStatisticsResponse(long issuedTickets, long soldTickets, long checkedInTickets, int checkInPercentage, List<DailySale> dailySales, List<TicketBreakdown> ticketBreakdown) {
    public record DailySale(String day, long ticketsSold) {}
    public record TicketBreakdown(Long showId, String showName, Long ticketTypeId, String ticketTypeName, long soldQuantity, long checkedInQuantity) {}
}
