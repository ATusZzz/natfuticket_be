package nhom03.natfuticket.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.CreateBookingRequest;
import nhom03.natfuticket.dto.response.BookingResponse;
import nhom03.natfuticket.security.CustomerUserDetails;
import nhom03.natfuticket.service.BookingService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class BookingController {
    private final BookingService service;

    @PostMapping("/api/bookings")
    public ResponseEntity<BookingResponse> create(@AuthenticationPrincipal CustomerUserDetails actor,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody CreateBookingRequest request) {
        return response(service.create(actor.getAccount().getAccountId(),key,request));
    }
    @GetMapping("/api/bookings/by-request/{key}")
    public ResponseEntity<BookingResponse> byKey(@AuthenticationPrincipal CustomerUserDetails actor,@PathVariable String key) {
        return response(service.findByKey(actor.getAccount().getAccountId(),key));
    }
    @GetMapping("/api/bookings/{code}")
    public ResponseEntity<BookingResponse> get(@AuthenticationPrincipal CustomerUserDetails actor,@PathVariable String code) {
        return response(service.get(actor.getAccount().getAccountId(),code));
    }
    @PostMapping("/api/bookings/{code}/cancel")
    public ResponseEntity<BookingResponse> cancel(@AuthenticationPrincipal CustomerUserDetails actor,@PathVariable String code) {
        return response(service.cancel(actor.getAccount().getAccountId(),code));
    }
    @GetMapping("/api/users/bookings")
    public ResponseEntity<BookingResponse.Page> list(@AuthenticationPrincipal CustomerUserDetails actor,
            @RequestParam(required=false) String status,@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="10") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list(actor.getAccount().getAccountId(),status,page,size));
    }
    private ResponseEntity<BookingResponse> response(BookingResponse body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
