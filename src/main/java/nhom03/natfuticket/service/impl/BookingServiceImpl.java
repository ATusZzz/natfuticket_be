package nhom03.natfuticket.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nhom03.natfuticket.dto.BookingAmounts;
import nhom03.natfuticket.dto.request.CreateBookingRequest;
import nhom03.natfuticket.dto.response.BookingResponse;
import nhom03.natfuticket.enums.BookingStatusEnum;
import nhom03.natfuticket.logging.TransactionLog;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.TicketReservationService;
import nhom03.natfuticket.service.BookingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import static org.springframework.http.HttpStatus.*;
import nhom03.natfuticket.service.PaymentConfirmationService;

@Service
@Slf4j
@RequiredArgsConstructor
@Transactional
public class BookingServiceImpl implements BookingService {
    private final BookingRepository repository;
    private final ObjectMapper mapper;
    private final UserRepository users;
    private final EventRepository events;
    private final ShowRepository shows;
    private final SystemSettingsRepository settingsRepository;
    private final BookingDetailRepository details;
    private final TicketReservationService reservations;
    private final PaymentConfirmationService confirmation;

    @Override
    public BookingResponse create(long accountId, String key, CreateBookingRequest raw) {
        validateKey(key);
        var request = normalize(raw);
        String hash = requestHash(request);
        long userId = lockCustomer(accountId);
        expirePending(userId);
        var previous = repository.findKeyRow(userId,key);
        if (previous.isPresent()) return repeatedRequest(userId,previous.get(),hash);
        ensureNoPending(userId);
        var show = lockShow(request.showId());
        var stocks = request.items().stream().map(item -> reservations.lockStock(item.ticketTypeId())).toList();
        var settings = settings();
        Instant now = now();
        validateTickets(request,show,stocks,settings,now);
        var amounts = calculateAmounts(request,stocks,settings.getFeePercent());
        if (amounts.total().compareTo(request.expectedTotalAmount())!=0) {
            throw new ResponseStatusException(CONFLICT,"Giá vé hoặc phí vừa thay đổi. Vui lòng tải lại và xác nhận số tiền mới.");
        }
        Instant expires = expiration(now,settings.getHoldMinutes(),stocks);
        return reserveAndSave(userId,key,hash,request,stocks,settings,amounts,now,expires);
    }

    private long lockCustomer(long accountId) {
        repository.setLockTimeout();
        return users.findCustomerForUpdate(accountId).orElseThrow(() -> new ResponseStatusException(FORBIDDEN,"Chỉ khách hàng được đặt vé."));
    }

    private CreateBookingRequest normalize(CreateBookingRequest r) {
        var items = r.items().stream().sorted(Comparator.comparing(CreateBookingRequest.Item::ticketTypeId)).toList();
        if (items.stream().map(CreateBookingRequest.Item::ticketTypeId).distinct().count()!=items.size())
            throw new ResponseStatusException(BAD_REQUEST,"Một loại vé chỉ được xuất hiện một lần.");
        return new CreateBookingRequest(r.showId(),r.contactName().strip(),r.contactEmail().strip(),
                r.contactPhone(),items,r.expectedTotalAmount().stripTrailingZeros());
    }

    private void validateKey(String key) {
        if (key==null || !key.matches("[A-Za-z0-9_-]{16,100}"))
            throw new ResponseStatusException(BAD_REQUEST,"Idempotency-Key không hợp lệ.");
    }

    private String requestHash(CreateBookingRequest request) {
        try {
            byte[] json=mapper.writeValueAsString(request).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    private void expirePending(long userId) {
        repository.findPendingRow(userId).filter(order -> !parseTime(order.getExpiresAt()).isAfter(now()))
                .ifPresent(order -> reservations.release(order.getId(),"HOLD_EXPIRED",now()));
    }

    private BookingResponse repeatedRequest(long userId, BookingOrderRow previous, String hash) {
        if (!hash.equals(previous.getRequestHash()))
            throw new ResponseStatusException(CONFLICT,"Yêu cầu đã thay đổi nhưng vẫn dùng key cũ. Vui lòng kiểm tra lại đơn đã đặt.");
        return detail(userId,previous.getCode());
    }

    private void ensureNoPending(long userId) {
        repository.findPendingRow(userId).ifPresent(order -> {
            throw new ResponseStatusException(CONFLICT,"Bạn đang có đơn "+order.getCode()+" chờ thanh toán. Vui lòng tiếp tục hoặc hủy đơn trong Đơn đặt vé.");
        });
    }

    private void validateTickets(CreateBookingRequest request, BookingShowRow show,
                                 List<BookingStockRow> stocks, BookingSettingsRow settings, Instant now) {
        if (!"PUBLISHED".equals(show.getEventStatus()) || parseTime(show.getEventEnd())==null || !parseTime(show.getEventEnd()).isAfter(now)
                || List.of("CANCELLED","COMPLETED").contains(show.getStatus()) || !parseTime(show.getEnd()).isAfter(now))
            throw new ResponseStatusException(CONFLICT,"Sự kiện hoặc suất diễn không còn nhận đặt vé.");
        long count=request.items().stream().mapToLong(CreateBookingRequest.Item::quantity).sum();
        if (count>settings.getMaxTickets())
            throw new ResponseStatusException(BAD_REQUEST,"Mỗi đơn tối đa "+settings.getMaxTickets()+" vé.");
        for (int i=0;i<stocks.size();i++) {
            var stock=stocks.get(i); int quantity=request.items().get(i).quantity();
            if (!stock.getShowId().equals(show.getId())) throw new ResponseStatusException(BAD_REQUEST,"Các loại vé phải thuộc đúng suất diễn đã chọn.");
            if (now.isBefore(parseTime(stock.getSaleStart())) || !now.isBefore(parseTime(stock.getSaleEnd())))
                throw new ResponseStatusException(CONFLICT,"Loại vé "+stock.getName()+" hiện không mở bán.");
            if (quantity>stock.getMaxPerOrder()) throw new ResponseStatusException(BAD_REQUEST,"Loại vé "+stock.getName()+" tối đa "+stock.getMaxPerOrder()+" vé mỗi đơn.");
            if (quantity>stock.getAvailable()) throw new ResponseStatusException(CONFLICT,"Loại vé "+stock.getName()+" không còn đủ số lượng. Vui lòng chọn lại.");
        }
    }

    private BookingAmounts calculateAmounts(CreateBookingRequest request,List<BookingStockRow> stocks,BigDecimal percent) {
        BigDecimal subtotal=BigDecimal.ZERO;
        for (int i=0;i<stocks.size();i++) subtotal=subtotal.add(stocks.get(i).getPrice().multiply(BigDecimal.valueOf(request.items().get(i).quantity())));
        return new BookingAmounts(subtotal,subtotal.multiply(percent).divide(BigDecimal.valueOf(100),0,RoundingMode.HALF_UP));
    }

    private Instant expiration(Instant now,int minutes,List<BookingStockRow> stocks) {
        Instant expires=now.plusSeconds(minutes*60L);
        for (var stock:stocks) if(parseTime(stock.getSaleEnd()).isBefore(expires)) expires=parseTime(stock.getSaleEnd());
        return expires;
    }

    private BookingResponse reserveAndSave(long userId,String key,String hash,CreateBookingRequest request,
            List<BookingStockRow> stocks,BookingSettingsRow settings,BookingAmounts amounts,Instant now,Instant expires) {
        String code="NATFU"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        long id=repository.insert(userId,code,key,hash,request.contactName(),request.contactEmail(),request.contactPhone(),
                now,expires,amounts.subtotal(),settings.getFeePercent(),amounts.fee());
        for (int i=0;i<stocks.size();i++) reservations.reserve(id,stocks.get(i),request.items().get(i).quantity());
        int ticketCount = request.items().stream().mapToInt(CreateBookingRequest.Item::quantity).sum();
        TransactionLog.afterCommit(() -> log.info(
                "Đã tạo đơn đặt vé bookingId={} userId={} showId={} ticketCount={}",
                id, userId, request.showId(), ticketCount));
        if (amounts.total().signum() == 0) confirmation.confirmFreeBooking(id);
        return detail(userId,code);
    }

    @Override public BookingResponse get(long accountId,String code) {
        long userId=lockCustomer(accountId); expirePending(userId);
        return detail(userId,code);
    }
    @Override public BookingResponse findByKey(long accountId,String key) {
        validateKey(key); long userId=lockCustomer(accountId); expirePending(userId);
        var order=repository.findKeyRow(userId,key).orElseThrow(()->new ResponseStatusException(NOT_FOUND,"Chưa tìm thấy đơn của yêu cầu này."));
        return detail(userId,order.getCode());
    }
    @Override public BookingResponse cancel(long accountId,String code) {
        long userId=lockCustomer(accountId); expirePending(userId);
        var order=ownedOrder(userId,code);
        if ("PENDING".equals(order.getStatus())) reservations.release(order.getId(),"USER_CANCELLED",now());
        else if (!"CANCELLED".equals(order.getStatus())) throw new ResponseStatusException(CONFLICT,"Chỉ được hủy đơn chưa xác nhận thanh toán.");
        return detail(userId,code);
    }
    @Override public BookingResponse.Page list(long accountId,String status,int page,int size) {
        String filter=status==null ? "" : status;
        if (!filter.isEmpty()) {
            try { BookingStatusEnum.valueOf(filter); }
            catch (IllegalArgumentException ex) { throw new ResponseStatusException(BAD_REQUEST,"Trạng thái đơn không hợp lệ."); }
        }
        if(page<0 || size<1 || size>50) throw new ResponseStatusException(BAD_REQUEST,"Phân trang không hợp lệ.");
        long userId=lockCustomer(accountId); expirePending(userId);
        long total=repository.count(userId,filter);
        var items=summaries(userId,filter,page,size);
        return new BookingResponse.Page(items,total,page,size,(long)(page+1)*size<total);
    }
    private Instant now() { return Instant.parse(repository.databaseTime()); }
    private Instant parseTime(String value) { return value == null ? null : Instant.parse(value); }

    private BookingOrderRow ownedOrder(long userId, String code) {
        return repository.findOwnedRow(userId,code).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn đặt vé."));
    }

    private BookingShowRow lockShow(long showId) {
        long eventId=shows.findEventId(showId).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND,"Không tìm thấy suất diễn."));
        events.lockEvent(eventId);
        return shows.findShowRow(showId).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND,"Không tìm thấy suất diễn."));
    }

    private BookingSettingsRow settings() {
        return settingsRepository.findSettingsRow().orElseThrow(() ->
                new ResponseStatusException(SERVICE_UNAVAILABLE,"Chưa có cấu hình đặt vé."));
    }

    private List<BookingResponse.Summary> summaries(long userId,String status,int page,int size) {
        return repository.findSummaryRows(userId,status,size,(long)page*size).stream().map(this::toSummary).toList();
    }

    private BookingResponse.Summary toSummary(BookingDetailRow row) {
        return new BookingResponse.Summary(row.getBookingCode(),row.getStatus(),row.getCancelReason(),
                parseTime(row.getBookingDate()),parseTime(row.getExpiresAt()),parseTime(row.getServerTime()),
                row.getEventTitle(),row.getEventSlug(),row.getThumbnailUrl(),row.getShowName(),
                parseTime(row.getStartsAt()),row.getVenueName(),row.getTotalAmount());
    }

    private BookingResponse detail(long userId,String code) {
        var row=repository.findDetailRow(userId,code).orElseThrow(() ->
                new ResponseStatusException(NOT_FOUND,"Không tìm thấy đơn đặt vé."));
        var items=details.findItemRows(userId,code).stream().map(this::toItem).toList();
        var payments=repository.findPaymentRows(userId,code).stream().map(this::toPayment).toList();
        return new BookingResponse(code,row.getStatus(),row.getCancelReason(),parseTime(row.getCancelledAt()),
                parseTime(row.getBookingDate()),parseTime(row.getExpiresAt()),parseTime(row.getServerTime()),
                row.getEventTitle(),row.getEventSlug(),row.getThumbnailUrl(),row.getShowId(),row.getShowName(),
                parseTime(row.getStartsAt()),row.getVenueName(),row.getContactName(),row.getContactEmail(),row.getContactPhone(),
                row.getSubtotal(),row.getPlatformFeePercent(),row.getPlatformFeeAmount(),row.getTotalAmount(),items,payments);
    }

    private BookingResponse.Item toItem(BookingItemRow row) {
        return new BookingResponse.Item(row.getTicketTypeId(),row.getName(),row.getQuantity(),row.getUnitPrice(),row.getSubtotal());
    }

    private BookingResponse.PaymentInfo toPayment(BookingPaymentRow row) {
        return new BookingResponse.PaymentInfo(row.getTransactionCode(),row.getMethod(),row.getStatus(),row.getAmount(),parseTime(row.getPaidAt()),
                row.getReason(),
                row.getRefundStatus(),
                row.getRefundAmount());
    }

}
