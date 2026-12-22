package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import nhom03.natfuticket.repository.*;
import nhom03.natfuticket.service.HomepageCacheService;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class TicketReservationServiceTests {
  private final TicketTypeRepository types = mock(TicketTypeRepository.class);
  private final BookingDetailRepository details = mock(BookingDetailRepository.class);
  private final BookingRepository bookings = mock(BookingRepository.class);
  private final TicketReservationServiceImpl service =
      new TicketReservationServiceImpl(types, details, bookings);

  private BookingLineRow line(long type, int quantity) {
    BookingLineRow line = mock(BookingLineRow.class);
    when(line.getTicketTypeId()).thenReturn(type);
    when(line.getQuantity()).thenReturn(quantity);
    return line;
  }

  private BookingStockRow stock(long id, int available) {
    BookingStockRow stock = mock(BookingStockRow.class);
    lenient().when(stock.getId()).thenReturn(id);
    lenient().when(stock.getAvailable()).thenReturn(available);
    when(types.findStockRow(id)).thenReturn(Optional.of(stock));
    return stock;
  }

  @Test
  void onlyCrossingZeroChangesHomepageAvailability() {
    var cache = mock(HomepageCacheService.class);
    service.setHomepageCache(cache);
    var row = stock(3, 5);
    when(row.getPrice()).thenReturn(BigDecimal.TEN);
    service.reserve(7, row, 3);
    verifyNoInteractions(cache);
    service.reserve(8, stockWithPrice(3, 2), 2);
    verify(cache).inventoryChanged();
    doReturn(List.of(line(3, 2))).when(details).findLines(8);
    stock(3, 0);
    service.release(8, "EXPIRED", Instant.now());
    verify(cache, times(2)).inventoryChanged();
    stock(3, 2);
    when(types.sellAvailable(3, 2)).thenReturn(1);
    assertTrue(service.recoverExpiredReservation(8));
    verify(cache, times(3)).inventoryChanged();
  }

  private BookingStockRow stockWithPrice(long id, int available) {
    BookingStockRow row = stock(id, available);
    when(row.getPrice()).thenReturn(BigDecimal.TEN);
    return row;
  }

  @Test
  void missingTicketTypeDoesNotWriteStock() {
    // Kiểm tra: loại vé không tồn tại trả 404 và không cập nhật tồn kho.
    assertEquals(
        404,
        assertThrows(ResponseStatusException.class, () -> service.lockStock(9))
            .getStatusCode()
            .value());
    verify(types, never()).changeReserved(anyLong(), anyInt());
  }

  @Test
  void reserveUsesPriceSnapshotAndExactLineTotal() {
    // Kiểm tra: giữ vé và lưu thành tiền theo giá tại thời điểm đặt.
    BookingStockRow stock = stock(3, 5);
    when(stock.getPrice()).thenReturn(new BigDecimal("12345"));
    service.reserve(7, stock, 3);
    verify(types).changeReserved(3, 3);
    verify(details).insertLine(7, 3, 3, new BigDecimal("12345"), new BigDecimal("37035"));
  }

  @Test
  void releaseAllLinesThenCancelWithOriginalReasonAndTime() {
    // Kiểm tra: nhả từng loại vé rồi lưu đúng lý do và thời điểm hủy.
    doReturn(List.of(line(1, 2), line(2, 3))).when(details).findLines(7);
    stock(1, 4);
    stock(2, 5);
    Instant now = Instant.now();
    service.release(7, "HOLD_EXPIRED", now);
    var order = inOrder(types, bookings);
    order.verify(types).changeReserved(1, -2);
    order.verify(types).changeReserved(2, -3);
    order.verify(bookings).cancelOrder(7, "HOLD_EXPIRED", now);
  }

  @Test
  void heldStockBecomesSoldForEveryLine() {
    // Kiểm tra: xác nhận bán đủ các loại vé đã giữ.
    doReturn(List.of(line(1, 2), line(2, 3))).when(details).findLines(7);
    stock(1, 4);
    stock(2, 5);
    when(types.sellReserved(anyLong(), anyInt())).thenReturn(1);
    service.convertHeldToSold(7);
    verify(types).sellReserved(1, 2);
    verify(types).sellReserved(2, 3);
  }

  @Test
  void heldStockMismatchStopsBeforeSellingFollowingType() {
    // Kiểm tra: dừng xác nhận khi số vé giữ không khớp.
    doReturn(List.of(line(1, 2), line(2, 3))).when(details).findLines(7);
    stock(1, 4);
    assertThrows(IllegalStateException.class, () -> service.convertHeldToSold(7));
    verify(types, never()).sellReserved(eq(2L), anyInt());
  }

  @Test
  void recoveryLocksEveryTypeBeforeSellingAny() {
    // Kiểm tra: khóa và kiểm tra đủ tồn kho trước khi bán lại đơn hết hạn.
    doReturn(List.of(line(1, 2), line(2, 3))).when(details).findLines(7);
    stock(1, 2);
    stock(2, 3);
    when(types.sellAvailable(anyLong(), anyInt())).thenReturn(1);
    assertTrue(service.recoverExpiredReservation(7));
    var order = inOrder(types);
    order.verify(types).findStockRow(1);
    order.verify(types).findStockRow(2);
    order.verify(types).sellAvailable(1, 2);
    order.verify(types).sellAvailable(2, 3);
  }

  @Test
  void oneInsufficientTypePreventsAllRecoveryWrites() {
    // Kiểm tra: thiếu một loại vé thì không bán lại bất kỳ loại nào.
    doReturn(List.of(line(1, 2), line(2, 3))).when(details).findLines(7);
    stock(1, 1);
    stock(2, 8);
    assertFalse(service.recoverExpiredReservation(7));
    verify(types).findStockRow(2);
    verify(types, never()).sellAvailable(anyLong(), anyInt());
  }

  @Test
  void failedRecoveryUpdateThrowsForTransactionRollback() {
    // Kiểm tra: cập nhật bán lại thất bại phải báo lỗi để transaction rollback.
    doReturn(List.of(line(1, 2))).when(details).findLines(7);
    stock(1, 2);
    assertThrows(IllegalStateException.class, () -> service.recoverExpiredReservation(7));
  }
}
