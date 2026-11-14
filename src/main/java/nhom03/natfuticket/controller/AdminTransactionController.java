package nhom03.natfuticket.controller;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import nhom03.natfuticket.dto.request.AdminTransactionSearchRequest;
import nhom03.natfuticket.dto.response.*;
import nhom03.natfuticket.service.AdminTransactionService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/transactions")
@RequiredArgsConstructor
public class AdminTransactionController {
    private final AdminTransactionService service;

    @GetMapping
    public ResponseEntity<AdminPageResponse<AdminTransactionResponse>> search(
            @Valid AdminTransactionSearchRequest request) {
        return ResponseEntity.ok(service.search(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AdminTransactionDetailResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(service.get(id));
    }
}
