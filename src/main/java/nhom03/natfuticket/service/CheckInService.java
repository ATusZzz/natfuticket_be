package nhom03.natfuticket.service;
import nhom03.natfuticket.dto.request.CheckInRequest; import nhom03.natfuticket.dto.response.CheckInResponse; public interface CheckInService { CheckInResponse checkIn(CheckInRequest request, Long accountId); }
