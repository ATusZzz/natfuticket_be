package nhom03.natfuticket.dto.response;
import java.time.Instant; public record CheckInResponse(String ticketCode,String holderName,String eventTitle,String showName,String ticketTypeName,Instant checkInTime) {}
