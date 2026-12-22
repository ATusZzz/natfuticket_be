package nhom03.natfuticket.controller;

import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.response.CheckInProgressResponse;
import nhom03.natfuticket.dto.response.StaffEventResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.StaffEventService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/staff/event")
@PreAuthorize("hasRole('STAFF')")
@RequiredArgsConstructor
public class StaffEventController {
    private final StaffEventService service;

    @GetMapping
    public StaffEventResponse event(@AuthenticationPrincipal CustomerUserDetails principal) {
        return service.schedule(principal.getAccount().getAccountId());
    }

    @GetMapping("/check-in-progress")
    public CheckInProgressResponse progress(@RequestParam(required = false) Long showId,
                                            @AuthenticationPrincipal CustomerUserDetails principal) {
        return service.progress(principal.getAccount().getAccountId(), showId);
    }
}
