package nhom03.natfuticket.controller;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.response.PublicBannerResponse;
import nhom03.natfuticket.service.BannerService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/banners")
@RequiredArgsConstructor
public class BannerController {
    private final BannerService service;

    @GetMapping
    public ResponseEntity<List<PublicBannerResponse>> active() {
        return ResponseEntity.ok(service.active());
    }
}
