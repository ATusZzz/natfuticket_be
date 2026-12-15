# Kiểm thử chức năng tổ chức sự kiện

## Phạm vi và nguyên tắc

Đối chiếu bảng use case 21–35 trong báo cáo đồ án với code hiện tại; hành vi của code được dùng để xác định kết quả kiểm thử, đồng thời ghi nhận riêng các điểm khác đặc tả và lỗi phát hiện. Các test unit dùng Mockito; test API dùng MockMvc với bộ lọc và phân quyền Spring Security thật, nhưng service được giả lập; test tích hợp chạy trên PostgreSQL riêng với schema và dữ liệu mẫu từ `database/natfu_ticket.sql`.

| Use case | Chức năng | Test liên quan và phạm vi |
| --- | --- | --- |
| 21 | Tạo, lưu nháp, gửi và cập nhật sự kiện | `OrganizerEventCreationTests`, `OrganizerSecurityApiTests`, `ZoneMapPostgresTest` |
| 22 | Tạo loại vé, màu và vùng sơ đồ | `OrganizerEventCreationTests`, `ZoneRequestTest`, `OrganizerSecurityApiTests`, `ZoneMapPostgresTest` |
| 23 | Danh sách sự kiện và lọc trạng thái | `OrganizerReportingTests`, `OrganizerSecurityApiTests` |
| 24 | Theo dõi tổng, bán, giữ và còn lại | `OrganizerReportingTests`, `OrganizerPostgresIntegrationTests` |
| 25 | Tình trạng và tỷ lệ bán vé | `OrganizerReportingTests` |
| 26 | Danh sách, lọc, chi tiết đơn | `OrganizerBookingAccessTest`; `OrganizerBookingDatabaseTest` có sẵn (cần fixture PostgreSQL riêng, chưa chạy trong lượt này) |
| 27 | Doanh thu và phí | `OrganizerReportingTests`, `OrganizerPostgresIntegrationTests` |
| 28 | Thống kê và khoảng thời gian | `OrganizerReportingTests`, `OrganizerPostgresIntegrationTests`; kiểm tra thanh toán trùng trong cùng ngày và khác ngày |
| 29 | Tạo nhân viên | `OrganizerStaffAndCancellationTests`, `OrganizerSecurityApiTests` |
| 30 | Vô hiệu hóa nhân viên | `OrganizerStaffAndCancellationTests`; bao gồm đặt lại mật khẩu mà giao diện hiện tại hỗ trợ |
| 31 | Tiến độ check-in | `OrganizerReportingTests`, `OrganizerPostgresIntegrationTests` |
| 32–33 | Check-in bằng QR hoặc mã thủ công | `OrganizerCheckInTests`, `OrganizerSecurityApiTests`, `TicketQrServiceTests` có sẵn |
| 34 | Hủy sự kiện | `OrganizerStaffAndCancellationTests`, `OrganizerSecurityApiTests`, `OrganizerPostgresIntegrationTests` |
| 35 | Tạo và chuyển xử lý hoàn tiền | `OrganizerRefundDispatchTests`, `RefundServiceTests`, `CancellationEmailServiceTest` có sẵn |

## Các ca trọng yếu

- Tạo nháp không có ảnh/suất diễn; gửi kiểm duyệt thiếu dữ liệu; tên vé trùng, vượt sức chứa, sai giờ bán hoặc giới hạn mỗi đơn; không cho người khác sửa và không cho sửa sau khi gửi.
- Màu vé và nhiều vùng gắn cùng vé; tọa độ ngoài khoảng bị API từ chối; test PostgreSQL hiện có kiểm tra tạo, thay và xóa vùng, cùng rollback khi lưu vùng không có ảnh sơ đồ.
- Khách chưa đăng nhập, CUSTOMER, STAFF và ADMIN bị từ chối truy cập các API quản lý chỉ dành cho ORGANIZER; thiếu CSRF hoặc lý do hủy rỗng không được gọi service.
- Số vé còn lại trừ cả vé đang giữ; trạng thái ưu tiên thời gian mở/đóng bán trước khi xác định hết vé; tính doanh thu và làm tròn phí trên tổng tiền; giới hạn trang và quyền xem đơn.
- Nhân viên được gắn đúng sự kiện, mật khẩu được mã hóa; ngừng sử dụng và đặt lại mật khẩu tăng phiên bản phiên đăng nhập; email trùng, không thuộc sự kiện và người tổ chức khác bị từ chối.
- Vé chỉ được check-in một lần; kiểm tra QR đã xác thực và mã tham chiếu, vé không hợp lệ, sai sự kiện/suất diễn, chưa tới ngày và nhân viên chưa được phân công.
- Hủy chỉ các suất chưa kết thúc hoặc chưa bị hủy; không hủy sự kiện kết thúc/đã hủy hay sự kiện của người khác; lỗi tạo hoàn tiền làm rollback cả trạng thái sự kiện và suất diễn trên PostgreSQL; tác vụ hoàn tiền và email chỉ được chuyển xử lý sau commit.

## Lỗi đã sửa

**Thống kê vé bán theo ngày bị đếm trùng nếu một đơn có nhiều payment SUCCESS.** `OrganizerPostgresIntegrationTests.stockRevenueAndCheckInStatisticsUseRealDatabaseRows` tạo một đơn gồm 2 vé và 2 payment SUCCESS: trước khi sửa, thống kê theo ngày trả về 4 thay vì 2. Truy vấn `OrganizerStatisticsRepository.findDailySales` hiện tính mỗi đơn một lần theo thời điểm thanh toán thành công đầu tiên, trước khi lọc khoảng ngày. Test bổ sung kiểm tra hai lần thanh toán ở hai ngày khác nhau, đơn nhiều loại vé và giao dịch thất bại.

Kết quả ngày 14/12/2026: nhóm 76 ca unit/API đã chọn (gồm test mới và test có sẵn) đạt 76/76; một ca PostgreSQL phát hiện lỗi thống kê. Sau khi sửa, nhóm 18 ca liên quan đến thống kê, đơn hàng và sơ đồ đã đạt trên PostgreSQL riêng. Sau đó bộ test backend mở rộng đạt 493/493 trên PostgreSQL 17 cục bộ; không chạy `CloudinaryConnectionTests` vì test này tải và xóa ảnh trên dịch vụ thật. Kết quả này không thay thế kết quả CI trên PostgreSQL 18.

## Khác biệt và giới hạn

- Số vé giữ trong code đọc từ `ticket_types.reserved_quantity`, thay vì tính trực tiếp các booking PENDING như phần mô tả cũ.
- Code check-in hiện chặn trước **ngày bắt đầu sự kiện** theo múi giờ Việt Nam; test không khẳng định đã có toàn bộ quy tắc giới hạn theo thời gian của từng suất diễn hoặc thời điểm kết thúc như đặc tả.
- Các test mock không kiểm chứng tính đúng của câu SQL, rollback thật, khả năng chịu tải hoặc tích hợp ngân hàng/email thật. Test PostgreSQL mới kiểm tra các tình huống được nêu, không đại diện toàn bộ dữ liệu thực tế. Các ca FE/E2E đã có là một bộ riêng và chưa được chạy lại trong lượt này.
- Chưa đo coverage JaCoCo, chưa xác minh CI hoặc tỷ lệ tự động hóa tổng thể. Không suy diễn đã đạt các ngưỡng của rubric từ số ca test.

## Chạy test

Từ thư mục `natfuticket`, dùng JDK 21 trở lên và Maven wrapper:

```powershell
.\mvnw.cmd "-Dtest=OrganizerEventCreationTests,OrganizerReportingTests,OrganizerBookingAccessTest,OrganizerStaffAndCancellationTests,OrganizerCheckInTests,OrganizerRefundDispatchTests,OrganizerSecurityApiTests,ZoneRequestTest,RefundServiceTests,TicketQrServiceTests,CancellationEmailServiceTest" test
```

Các test `OrganizerPostgresIntegrationTests` và `ZoneMapPostgresTest` chỉ chạy khi bật `-Dnatfu.test.zonemap=true`; chúng trỏ cố định đến PostgreSQL tại `127.0.0.1:55449/postgres`, user `zone_test`. Phải tự tạo **database thử nghiệm riêng, trống**, khởi tạo `database/natfu_ticket.sql` vào database đó và tuyệt đối không trỏ vào database đang sử dụng. `ZoneMapPostgresTest` có ghi dữ liệu và không tự rollback toàn bộ; chỉ chạy trên database có thể bỏ.

```powershell
.\mvnw.cmd "-Dtest=OrganizerPostgresIntegrationTests,ZoneMapPostgresTest" "-Dnatfu.test.zonemap=true" test
```

Trên máy này, Mockito không tự gắn agent thành công trong sandbox. Khi cần, truyền thêm `-DargLine=-javaagent:<đường-dẫn-mockito-core-jar>`; không đưa đường dẫn phụ thuộc máy cá nhân vào cấu hình dự án.
