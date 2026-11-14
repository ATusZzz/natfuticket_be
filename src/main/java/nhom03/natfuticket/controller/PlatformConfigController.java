package nhom03.natfuticket.controller;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.response.PlatformConfigResponse;
import nhom03.natfuticket.service.SystemSettingsService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/platform-config")
@RequiredArgsConstructor
public class PlatformConfigController {
    private final SystemSettingsService service;

    // Only operational/display values are stored here. Credentials remain environment variables.
    @GetMapping
    public ResponseEntity<PlatformConfigResponse> get() {
        return ResponseEntity.ok(service.publicConfig());
    }
}
