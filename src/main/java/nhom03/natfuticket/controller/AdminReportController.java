package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminRevenueExportRequest;
import nhom03.natfuticket.dto.request.AdminRevenueRequest;
import nhom03.natfuticket.dto.response.AdminDashboardResponse;
import nhom03.natfuticket.dto.response.AdminRevenueResponse;
import nhom03.natfuticket.service.AdminReportService;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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

    @GetMapping("/revenue/export")
    public ResponseEntity<byte[]> export(
            @Valid AdminRevenueRequest request, @Valid AdminRevenueExportRequest export) {
        byte[] csv = service.export(request, export);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("doanh-thu-" + export.type() + ".csv")
                                .build()
                                .toString())
                .body(csv);
    }

    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> dashboard() {
        return ResponseEntity.ok(service.dashboard());
    }
}
