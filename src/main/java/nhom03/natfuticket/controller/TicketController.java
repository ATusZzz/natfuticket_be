package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.TicketSearchRequest;
import nhom03.natfuticket.dto.response.TicketDetailResponse;
import nhom03.natfuticket.dto.response.TicketPageResponse;
import nhom03.natfuticket.dto.response.TicketQrResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.TicketService;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TicketController {
    private final TicketService tickets;

    @GetMapping("/api/users/tickets")
    public ResponseEntity<TicketPageResponse> getMyTickets(
            @AuthenticationPrincipal CustomerUserDetails actor,
            @Valid @ModelAttribute TicketSearchRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(tickets.getMyTickets(actor.getAccount().getAccountId(), request));
    }

    @GetMapping("/api/users/tickets/{code}")
    public ResponseEntity<TicketDetailResponse> getMyTicket(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(tickets.getMyTicket(actor.getAccount().getAccountId(), code));
    }

    @GetMapping("/api/users/tickets/{code}/qr")
    public ResponseEntity<TicketQrResponse> getMyTicketQr(
            @AuthenticationPrincipal CustomerUserDetails actor, @PathVariable String code) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(tickets.getQr(actor.getAccount().getAccountId(), code));
    }
}
