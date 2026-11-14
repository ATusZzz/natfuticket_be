package nhom03.natfuticket.dto.response;
import java.util.List;
public record StaffAccountResponse(Long accountId,Long userId,String fullName,String email,String phone,boolean active) { public record ListResponse(List<StaffAccountResponse> items) {} }
