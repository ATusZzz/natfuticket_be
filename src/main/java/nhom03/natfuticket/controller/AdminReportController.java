package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.dto.response.AdminDashboardResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse;
import nhom03.natfuticket.service.AdminReportService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminReportController {
    private final AdminReportService service;

    @GetMapping("/revenue")
    public ResponseEntity<AdminRevenueResponse> revenue(@Valid AdminRevenueRequest request) {
        return ResponseEntity.ok(service.revenue(request));
    }

    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> dashboard() {
        return ResponseEntity.ok(service.dashboard());
    }
}
