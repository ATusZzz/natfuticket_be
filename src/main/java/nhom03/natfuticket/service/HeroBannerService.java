package nhom03.natfuticket.service;

import java.util.List;
import nhom03.natfuticket.dto.request.HeroOrderRequest;
import nhom03.natfuticket.dto.response.*;

public interface HeroBannerService {
    AdminPageResponse<HeroEventResponse> upcoming(String query, int page, int size);
    List<HeroSelectionResponse> selected();
    List<PublicBannerResponse> visible();
    void select(long eventId, long actorId);
    void reorder(HeroOrderRequest request, long actorId);
    void remove(long bannerId, long actorId);
}
