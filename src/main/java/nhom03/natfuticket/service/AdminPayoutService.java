package nhom03.natfuticket.service;

import nhom03.natfuticket.dto.request.AdminPayoutRequest.*;
import nhom03.natfuticket.dto.request.AdminPayoutSearchRequest;
import nhom03.natfuticket.dto.response.AdminPayoutResponse.*;

public interface AdminPayoutService {
    Overview search(AdminPayoutSearchRequest request);

    byte[] export(AdminPayoutSearchRequest request);

    Detail detail(Long eventId, Long actor);

    Detail create(Create request, Long actor);

    Detail decide(Long id, String action, Decision request, Long actor);

    Detail confirm(Long id, Confirm request, Long actor);
}
