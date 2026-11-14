package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminBannerImageRequest;
import nhom03.natfuticket.dto.response.BannerImageResponse;
import nhom03.natfuticket.service.BannerImageService;

import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.TimeUnit;

@RestController
@RequiredArgsConstructor
public class BannerImageController {
    private final BannerImageService service;

    @PostMapping(
            value = "/api/admin/banners/images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BannerImageResponse> upload(
            @Valid @ModelAttribute AdminBannerImageRequest request) {
        return ResponseEntity.status(201).body(service.upload(request));
    }

    @GetMapping("/api/banners/images/{name}")
    public ResponseEntity<Resource> read(@PathVariable String name) {
        Resource resource = service.read(name);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS))
                .contentType(name.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .body(resource);
    }
}
