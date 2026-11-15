package nhom03.natfuticket.dto.response;
public record CheckInProgressResponse(long validTickets,long checkedInTickets,long remainingTickets,int percentage) {}
