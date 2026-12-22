package nhom03.natfuticket.service.impl;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import nhom03.natfuticket.dto.request.CheckInRequest;
import nhom03.natfuticket.dto.response.CheckInResponse;
import nhom03.natfuticket.entity.Ticket;
import nhom03.natfuticket.enums.EventStatusEnum;
import nhom03.natfuticket.enums.RoleEnum;
import nhom03.natfuticket.service.EventCompletionRules;
import nhom03.natfuticket.enums.TicketStatusEnum;
import nhom03.natfuticket.repository.AccountRepository;
import nhom03.natfuticket.service.StaffEventService;
import nhom03.natfuticket.repository.TicketRepository;
import nhom03.natfuticket.service.CheckInService;
import nhom03.natfuticket.service.TicketQrService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CheckInServiceImpl implements CheckInService {
    private static final ZoneId EVENT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final TicketRepository tickets;
    private final AccountRepository accounts;
    private final StaffEventService staffEvents;
    private final TicketQrService ticketQr;

    @Override
    @Transactional
    public CheckInResponse checkIn(CheckInRequest request, Long accountId) {
        var account = accounts.findById(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ."));
        if (account.getRole() == RoleEnum.STAFF) {
            var assigned = staffEvents.requireAssignedEvent(accountId);
            if (!assigned.getEventId().equals(request.eventId())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được phân công cho sự kiện này.");
            }
            if (request.showId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn suất diễn trước khi soát vé.");
            }
        } else if (account.getRole() != RoleEnum.ORGANIZER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền soát vé.");
        }
        Ticket ticket = resolveTicket(request);
        var event = ticket.getShow().getEvent();
        if (!event.getEventId().equals(request.eventId())
                || request.showId() != null && !ticket.getShow().getShowId().equals(request.showId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vé không thuộc sự kiện hoặc suất diễn đang soát.");
        }
        if (account.getRole() == RoleEnum.ORGANIZER
                && !event.getOrganizer().getAccount().getAccountId().equals(accountId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không có quyền soát vé của sự kiện này.");
        }
        if (event.getStatus() != EventStatusEnum.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sự kiện không mở soát vé.");
        }
        Instant now = Instant.now();
        if (!EventCompletionRules.canScanShow(ticket.getShow().getStatus(), ticket.getShow().getEndTime(), now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Suất diễn đã hủy hoặc đã kết thúc.");
        }
        if (event.getStartDate() != null && now.atZone(EVENT_ZONE).toLocalDate().isBefore(event.getStartDate().atZone(EVENT_ZONE).toLocalDate()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể soát vé từ ngày diễn ra sự kiện.");
        if (Boolean.TRUE.equals(ticket.getIsCheckedIn()) || ticket.getStatus() == TicketStatusEnum.USED)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vé này đã được check-in trước đó.");
        if (ticket.getStatus() != TicketStatusEnum.VALID)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vé không còn hiệu lực.");
        ticket.setStatus(TicketStatusEnum.USED);
        ticket.setIsCheckedIn(true);
        ticket.setCheckInTime(now);
        tickets.save(ticket);
        return new CheckInResponse(ticket.getTicketCode(), ticket.getHolderName(), event.getTitle(), ticket.getShow().getShowName(), ticket.getTicketType().getName(), ticket.getCheckInTime());
    }

    private Ticket resolveTicket(CheckInRequest request) {
        if (request.qrToken() == null || request.qrToken().isBlank()) {
            return tickets.findForCheckIn(request.ticketCode().trim().replace("#", ""))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy vé."));
        }

        try {
            Claims claims = ticketQr.verifyToken(request.qrToken().trim());
            String ticketCode = claims.getSubject();
            Object hashClaim = claims.get("qr_token_hash");
            if (ticketCode == null || ticketCode.isBlank() || !(hashClaim instanceof String qrTokenHash) || qrTokenHash.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã QR không hợp lệ.");
            }
            return tickets.findForCheckInByQrReference(ticketCode, qrTokenHash)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Mã QR không khớp với vé hợp lệ."));
        } catch (JwtException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mã QR không hợp lệ hoặc đã hết hạn.");
        }
    }
}
