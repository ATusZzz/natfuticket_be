package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.dto.request.AdminTransactionSearchRequest;
import nhom03.natfuticket.dto.response.*;
import nhom03.natfuticket.entity.Payment;
import nhom03.natfuticket.enums.PaymentStatusEnum;
import nhom03.natfuticket.repository.AdminPaymentRepository;
import nhom03.natfuticket.service.AdminTransactionService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneId;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
@PreAuthorize("hasRole('ADMIN')")
public class AdminTransactionServiceImpl implements AdminTransactionService {
    private final AdminPaymentRepository repository;
    private final ZoneId zone;

    public AdminTransactionServiceImpl(
            AdminPaymentRepository repository, @Value("${app.events.time-zone}") String zone) {
        this.repository = repository;
        this.zone = ZoneId.of(zone);
    }

    @Override
    public AdminPageResponse<AdminTransactionResponse> search(
            AdminTransactionSearchRequest request) {
        var range = AdminDateRange.parse(request.from(), request.to(), zone, false);
        Specification<Payment> filter = (root, query, cb) -> cb.conjunction();
        if (request.status() != null)
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.equal(
                                            root.get("status"),
                                            PaymentStatusEnum.valueOf(request.status())));
        if (request.method() != null && !request.method().isBlank())
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.equal(root.get("paymentMethod"), request.method().strip()));
        if (range.fromTime() != null)
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(
                                            root.get("paymentTime"), range.fromTime()));
        if (range.untilTime() != null)
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.lessThan(root.get("paymentTime"), range.untilTime()));
        if (request.q() != null && !request.q().isBlank()) {
            String q =
                    "%"
                            + request.q()
                                    .strip()
                                    .toLowerCase(Locale.ROOT)
                                    .replace("\\", "\\\\")
                                    .replace("%", "\\%")
                                    .replace("_", "\\_")
                            + "%";
            filter =
                    filter.and(
                            (root, query, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("transactionCode")), q, '\\'),
                                            cb.like(
                                                    cb.lower(
                                                            root.join("booking")
                                                                    .get("bookingCode")),
                                                    q,
                                                    '\\')));
        }
        return AdminPageResponse.from(
                repository
                        .findAll(
                                filter,
                                PageRequest.of(
                                        request.page() == null ? 0 : request.page(),
                                        request.size() == null ? 10 : request.size(),
                                        Sort.by(Sort.Direction.DESC, "paymentId")))
                        .map(this::response));
    }

    @Override
    public AdminTransactionDetailResponse get(Long id) {
        Payment payment =
                repository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Không tìm thấy giao dịch."));
        var items =
                payment.getBooking().getDetails().stream()
                        .map(
                                detail ->
                                        new AdminTransactionDetailResponse.Item(
                                                detail.getTicketType()
                                                        .getShow()
                                                        .getEvent()
                                                        .getTitle(),
                                                detail.getTicketType().getName(),
                                                detail.getQuantity(),
                                                detail.getUnitPrice(),
                                                detail.getSubtotal()))
                        .toList();
        return new AdminTransactionDetailResponse(response(payment), items);
    }

    private AdminTransactionResponse response(Payment p) {
        var b = p.getBooking();
        return new AdminTransactionResponse(
                p.getPaymentId(),
                p.getTransactionCode(),
                p.getGatewayTransactionId(),
                p.getPaymentMethod(),
                p.getAmount(),
                p.getStatus(),
                p.getPaymentTime(),
                b.getBookingId(),
                b.getBookingCode(),
                b.getStatus(),
                b.getContactName(),
                b.getContactEmail());
    }
}
