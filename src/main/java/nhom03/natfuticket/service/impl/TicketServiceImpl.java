package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import nhom03.natfuticket.dto.request.TicketSearchRequest;
import nhom03.natfuticket.dto.response.TicketDetailResponse;
import nhom03.natfuticket.dto.response.TicketPageResponse;
import nhom03.natfuticket.dto.response.TicketQrResponse;
import nhom03.natfuticket.dto.response.TicketSummaryResponse;
import nhom03.natfuticket.entity.Booking;
import nhom03.natfuticket.entity.BookingDetail;
import nhom03.natfuticket.entity.Ticket;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.ShowStatusEnum;
import nhom03.natfuticket.enums.TicketStatusEnum;
import nhom03.natfuticket.repository.TicketRepository;
import nhom03.natfuticket.service.TicketQrService;
import nhom03.natfuticket.service.TicketService;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TicketServiceImpl implements TicketService {
    private final TicketRepository tickets;
    private final TicketQrService qr;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void issueTickets(Booking b) {
        // Mỗi vị trí trong chi tiết đơn chỉ được cấp một vé.
        for (BookingDetail line : b.getDetails()) {
            if (tickets.countIssued(line.getBookingDetailId()) != 0)
                throw new IllegalStateException("Đơn đã có vé.");
            for (int i = 1; i <= line.getQuantity(); i++) {
                Ticket t = new Ticket();
                t.setBookingDetail(line);
                t.setTicketType(line.getTicketType());
                t.setShow(line.getTicketType().getShow());
                t.setTicketCode(
                        "NFT"
                                + UUID.randomUUID()
                                        .toString()
                                        .replace("-", "")
                                        .toUpperCase(Locale.ROOT));
                t.setIssuedIndex(i);
                t.setQrTokenHash(qr.createReferenceHash());
                t.setHolderName(b.getContactName());
                t.setHolderEmail(b.getContactEmail());
                t.setHolderPhone(b.getContactPhone());
                tickets.save(t);
            }
        }
    }

    @Override
    public TicketPageResponse getMyTickets(long accountId, TicketSearchRequest r) {
        int page = r.page() == null ? 0 : r.page(), size = r.size() == null ? 4 : r.size();
        String status = r.status() == null ? "ALL" : r.status(),
                query = r.q() == null ? "" : r.q().strip();
        long total = tickets.countMyTickets(accountId, status, query);
        List<TicketSummaryResponse> items =
                tickets
                        .findMyTicketRows(accountId, status, query, PageRequest.of(page, size))
                        .stream()
                        .map(this::toSummary)
                        .toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String s : List.of("VALID", "USED", "CANCELLED", "EXPIRED")) counts.put(s, 0L);
        for (var row : tickets.countMyTicketsByStatus(accountId))
            counts.put(row.getStatus(), row.getQuantity());
        return new TicketPageResponse(
                items, total, page, size, (long) (page + 1) * size < total, counts);
    }

    @Override
    public TicketDetailResponse getMyTicket(long accountId, String code) {
        Ticket t = findOwnedTicket(accountId, code);
        return new TicketDetailResponse(
                toSummary(t),
                t.getBookingDetail().getBooking().getBookingCode(),
                t.getHolderEmail(),
                t.getHolderPhone(),
                t.getShow().getVenue().getAddress(),
                t.getBookingDetail().getUnitPrice(),
                t.getCheckInTime());
    }

    @Override
    public TicketQrResponse getQr(long accountId, String code) {
        Ticket t = findOwnedTicket(accountId, code);
        validateQrEligibility(t);
        String token = qr.createToken(t);
        return new TicketQrResponse(
                token, qr.verifyToken(token).getExpiration().toInstant(), Instant.now());
    }

    private Ticket findOwnedTicket(long accountId, String code) {
        return tickets.findMyTicketDetail(accountId, code)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Không tìm thấy vé."));
    }

    private void validateQrEligibility(Ticket t) {
        String status = resolveDisplayStatus(t);
        if (!"VALID".equals(status)) {
            log.debug("Từ chối cấp mã QR ticketId={} status={}", t.getTicketId(), status);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Vé không còn hiệu lực để sử dụng mã QR.");
        }
    }

    private String resolveDisplayStatus(Ticket t) {
        if (t.getStatus() == TicketStatusEnum.USED) return "USED";
        if (t.getStatus() == TicketStatusEnum.CANCELLED
                || t.getShow().getStatus() == ShowStatusEnum.CANCELLED
                || t.getShow().getEvent().getStatus() == EventStatusEnum.CANCELLED)
            return "CANCELLED";
        if (t.getStatus() == TicketStatusEnum.EXPIRED
                || t.getShow().getStatus() == ShowStatusEnum.COMPLETED
                || !t.getShow().getEndTime().isAfter(Instant.now())) return "EXPIRED";
        return "VALID";
    }

    private TicketSummaryResponse toSummary(Ticket t) {
        return new TicketSummaryResponse(
                t.getTicketCode(),
                resolveDisplayStatus(t),
                t.getShow().getEvent().getTitle(),
                t.getShow().getEvent().getThumbnailUrl(),
                t.getShow().getShowName(),
                t.getShow().getStartTime(),
                t.getShow().getVenue().getName(),
                t.getTicketType().getName(),
                t.getHolderName());
    }
}
