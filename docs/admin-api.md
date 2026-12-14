# Admin System & Core Setup

Phần triển khai được chia thành bốn nhánh/PR nối tiếp: `feat/tlcn-14-user-permissions` → `feat/tlcn-15-event-review` → `feat/tlcn-16-transactions-settings-banners` → `feat/tlcn-17-platform-revenue`. Review và merge theo thứ tự này; tất cả PR lấy develop làm base; sau khi PR trước merge, diff PR kế tiếp tự thu gọn. Dùng Create a merge commit để giữ lịch sử phụ thuộc; nếu squash/rebase, cần cập nhật lại chuỗi nhánh trước khi merge tiếp. Giữ package hiện có `nhom03.natfuticket`; các controller chỉ gọi interface service, nghiệp vụ đặt trong `service/impl`, truy vấn đặt tại repository, dữ liệu vào/ra dùng DTO.

## Cấu trúc

| Module | Controller | Service / implementation | Repository |
| --- | --- | --- | --- |
| User, vai trò | `AdminUserController` | `AdminUserService` / `AdminUserServiceImpl` | `AdminUserRepository`, `RefreshTokenRepository` |
| Duyệt sự kiện | `AdminEventController` | `AdminEventService` / `AdminEventServiceImpl` | `AdminEventRepository` |
| Banner | `AdminBannerController`, `BannerController` | `BannerService` / `BannerServiceImpl` | `BannerRepository` |
| Ảnh banner | `BannerImageController` | `BannerImageService` / `BannerImageServiceImpl` | Metadata banner ở `BannerRepository`; file được kiểm tra và lưu tại storage |
| Cấu hình | `AdminSettingsController`, `PlatformConfigController` | `SystemSettingsService` / `SystemSettingsServiceImpl` | `SystemSettingsRepository` |
| Giao dịch | `AdminTransactionController` | `AdminTransactionService` / `AdminTransactionServiceImpl` | `AdminPaymentRepository` |
| Tổng quan, doanh thu | `AdminReportController` | `AdminReportService` / `AdminReportServiceImpl` | `AdminReportRepository`, `AdminPayoutRepository`, repository user/event |
| Lịch sử thao tác | Các service ghi lịch sử trong transaction | `AdminAuditService` / `AdminAuditServiceImpl` | `AdminAuditLogRepository` |

Request DTO tại `dto/request/Admin*Request`; response DTO tại `dto/response`. DTO công khai tách khỏi response quản trị (`PlatformConfigResponse`, `PublicBannerResponse`).

## Database và chạy ứng dụng

Khởi tạo database PostgreSQL trống bằng `database/natfu_ticket.sql`; file bao gồm schema, cấu hình quản trị và dữ liệu mẫu. Script từ chối chạy nếu schema `public` đã có bảng và không dùng để nâng cấp database đang có dữ liệu. Dự án không dùng Flyway và giữ `ddl-auto=validate`.

Script chạy trong transaction, chỉ tạo ba bảng và index mới:

- `system_settings`: một bản ghi cấu hình, có `version` để kiểm tra cập nhật đồng thời.
- `banners`: banner trang chủ, lịch hiển thị và `version`.
- `admin_audit_logs`: người thực hiện, đối tượng, hành động, lý do và giá trị trước/sau.

Script không tạo tài khoản Admin, không sửa cấu trúc bảng cũ và không cập nhật tài khoản, sự kiện, đơn hàng, thanh toán hoặc payout cũ. `ON CONFLICT DO NOTHING` giữ cấu hình đã có khi chạy lại. Mật khẩu, JWT và thông tin SMTP tiếp tục nằm trong biến môi trường.

Ban đầu script chỉ chạy trên PostgreSQL thử nghiệm riêng tại loopback trong lúc chờ review. **Ngày 13/11/2026, sau khi bạn xác nhận nhóm đã duyệt, đã áp dụng script vào database development dùng chung đang cấu hình trong `.env`.** Migration commit thành công: ba bảng mới đầy đủ, `system_settings` có một bản ghi ban đầu, hai bảng còn lại rỗng. Metadata cột của các bảng cũ được đối chiếu trước/sau và giữ nguyên.

Đã chạy `./mvnw.cmd spring-boot:run` với DB chung và nhận `Started NatfuticketApplication`, Tomcat cổng 8080. Các API banner/cấu hình/sự kiện và proxy FE trả 200; API user/Admin trả 401 khi chưa đăng nhập. Đã dừng phiên BE kiểm tra để bạn tự khởi động. Không cần áp dụng lại migration trên DB chung hiện tại; môi trường DB mới vẫn cần chuẩn bị schema nền và script này.

Sau khi schema sẵn sàng, chạy BE như trước bằng `./mvnw.cmd spring-boot:run`; FE dùng `npm.cmd run dev`. Đăng nhập bằng tài khoản Admin kiểm thử đã được nhóm cấp. Mỗi nhiệm vụ có commit riêng để review và merge riêng ở cả repo BE và FE.

## API quản trị

Toàn bộ `/api/admin` và `/api/admin/**` yêu cầu `ADMIN`. Service cũng kiểm tra quyền bằng `@PreAuthorize`. Giữ JWT cookie, CSRF và các route xác thực hiện có. Các request ghi phải gửi cookie cùng `X-XSRF-TOKEN` lấy theo luồng `GET /api/auth/csrf`.

| Method | URL | Nội dung |
| --- | --- | --- |
| GET | `/api/admin/users?q=&role=&active=&page=0&size=10` | Tìm tên/email, lọc role và trạng thái, phân trang |
| GET | `/api/admin/users/{id}` | Thông tin user, không gồm mật khẩu/token |
| PATCH | `/api/admin/users/{id}/status` | `{ "active": false, "reason": "..." }` |
| PATCH | `/api/admin/users/{id}/role` | `{ "role": "ORGANIZER", "reason": "..." }` |
| GET | `/api/admin/events?q=&status=PENDING_REVIEW&page=0&size=10` | Danh sách sự kiện quản trị |
| GET | `/api/admin/events/{id}` | Hồ sơ, suất diễn, loại vé, tối đa 50 quyết định gần nhất |
| PATCH | `/api/admin/events/{id}/review` | `{ "decision": "PUBLISHED", "reason": "..." }` hoặc `REJECTED` |
| GET | `/api/admin/settings` | Cấu hình và version hiện tại |
| PUT | `/api/admin/settings` | Toàn bộ cấu hình, version hiện tại, reason |
| GET | `/api/admin/banners?page=0&size=10` | Danh sách banner, gồm cả tắt/chưa đến lịch |
| POST | `/api/admin/banners` | Tạo banner, `version: null` |
| PUT | `/api/admin/banners/{id}` | Cập nhật banner kèm version hiện tại |
| DELETE | `/api/admin/banners/{id}` | JSON body `{ "version": 1, "reason": "..." }` |
| POST | `/api/admin/banners/images` | Multipart form, field `file`, PNG/JPEG tối đa 5 MB |
| GET | `/api/admin/transactions?q=&status=&method=&from=&to=&page=0&size=10` | Tra cứu giao dịch, phân trang |
| GET | `/api/admin/transactions/{id}` | Chi tiết giao dịch và các dòng đặt vé |
| GET | `/api/admin/revenue?from=2026-11-01&to=2026-11-30` | Doanh thu và đối soát trong khoảng ngày |
| GET | `/api/admin/revenue/export?startDate=2026-11-01&endDate=2026-11-30&type=summary_by_event` | Tải báo cáo CSV theo sự kiện hoặc từng giao dịch |
| GET | `/api/admin/dashboard` | Số tài khoản/sự kiện và thống kê tháng hiện tại |

Phân trang theo dạng hiện có của dự án: `{ items, page, size, total, hasMore }`; page bắt đầu từ 0, size tối đa 50. Lý do thao tác bắt buộc, tối đa 500 ký tự.

Banner request gồm `version`, `title`, `imageUrl`, `targetUrl`, `enabled`, `sortOrder`, `startsAt`, `endsAt`, `reason`. Hai mốc thời gian nhận ISO-8601 có offset/UTC và có thể null. Khi có cả hai mốc, kết thúc phải sau bắt đầu. Link nhận đường dẫn nội bộ hoặc HTTPS; ảnh nhận HTTPS hoặc đường dẫn ảnh đã tải lên.

Cấu hình gồm `version`, `ticketHoldMinutes` (5–60), `maxTicketsPerOrder` (1–20), `platformFeePercent` (0–30, tối đa hai số lẻ), `enableRefunds`, `refundDeadlineHours` (0–720), `platformName`, `supportEmail`, `supportPhone`, `maintenanceMode`, `reason`.

## API công khai và tích hợp

- `GET /api/banners` trả banner nhập thủ công theo lịch và thứ tự đã cấu hình.
- Hero Slider gọi `GET /api/banners?source=events`. Mỗi slide dùng tên và ảnh bìa lúc chọn. Sự kiện phải còn công khai và có ít nhất một suất SCHEDULED trong tương lai.
- Khi danh sách lựa chọn không có slide hợp lệ, API trả một sự kiện công khai có ảnh bìa HTTPS và suất sắp tới gần nhất. Cách chọn mặc định chỉ đọc dữ liệu. Nếu database không có sự kiện đủ điều kiện, API trả mảng rỗng.
- Màn Admin tìm ứng viên qua `GET /api/admin/banners/events?q=&page=0&size=10` và đọc lựa chọn qua `GET /api/admin/banners/selection`. POST vào danh sách với `{ "eventId": 7 }` để chọn. DELETE vào `/selection/{bannerId}` để gỡ. PUT vào `/selection/order` với hai mảng ID banner `previous` và `order` để sắp xếp. Hai đường dẫn cuối cùng thuộc `/api/admin/banners`.
- Tối đa 20 sự kiện được chọn. Bản ghi trong bảng `banners` dùng liên kết nội bộ chứa `heroEvent` và `slug`. Gỡ sự kiện sẽ tắt bản ghi. Gửi thứ tự cũ sau khi Admin khác thay đổi danh sách trả về 409.
- `GET /api/banners/images/{filename}`: đọc ảnh đã kiểm tra và lưu bằng UUID. Ảnh được giải mã/ghi lại, chỉ nhận PNG/JPEG tối đa 4096 × 4096; không nhận SVG hoặc dùng tên file do người dùng cung cấp.
- `GET /api/platform-config`: cấu hình vận hành công khai để các module sử dụng, không chứa khóa/mật khẩu hoặc metadata chỉnh sửa.

Khi `maintenanceMode=true`, filter chặn API dữ liệu cho khách và tài khoản thường bằng 503 `ErrorResponse`. Admin vẫn truy cập được; đăng nhập/đăng xuất, CSRF, đọc cấu hình và ảnh banner vẫn khả dụng. Khi false, không chặn các luồng cũ.

Phần BE hiện chưa có API đặt vé/hoàn tiền hoàn chỉnh. Các tham số giữ vé, giới hạn số vé và phí được lưu/cung cấp qua service/API cấu hình để người làm các module đó sử dụng. Triển khai này không viết lại luồng đặt vé/thanh toán của đồng đội hoặc tính lại giao dịch lịch sử.

## Các quy tắc dữ liệu

- Tài khoản có một role thuộc enum hiện có: `CUSTOMER`, `ORGANIZER`, `STAFF`, `ADMIN`.
- Không tự khóa/tự đổi role; không loại bỏ Admin hoạt động cuối cùng. Cấp Admin yêu cầu email đã xác thực.
- Khóa/mở hoặc đổi role tăng `sessionVersion`, xóa refresh token và ghi audit trong cùng transaction. Filter JWT hiện có vô hiệu token cũ ở các request tiếp theo.
- Thao tác user khóa các Admin theo thứ tự ổn định, kiểm tra lại quyền của người thực hiện sau khi lấy khóa để xử lý trường hợp hai Admin thao tác đồng thời.
- Duyệt/từ chối chỉ từ `PENDING_REVIEW`. Khóa dòng sự kiện đảm bảo hai quyết định đồng thời chỉ một quyết định được ghi. Quy tắc công khai của API sự kiện cũ được giữ.
- Banner/cấu hình cập nhật với version cũ nhận 409 để tránh ghi đè thay đổi của người khác.
- Tra cứu giao dịch chỉ đọc kết quả do module thanh toán ghi nhận; không tự đánh dấu thanh toán thành công hoặc tạo giao dịch ngân hàng giả.
- Các thay đổi user, sự kiện, banner và cấu hình có audit cùng transaction; lỗi sẽ rollback cả nghiệp vụ và lịch sử.

## Định nghĩa báo cáo doanh thu

Cả hai API báo cáo chỉ cho phép Admin đọc. Dùng `from` và `to` hoặc `startDate` và `endDate` theo định dạng `YYYY-MM-DD`. Nếu gửi hai tên cho cùng một mốc, giá trị phải trùng nhau. Bỏ cả hai mốc để lấy tháng hiện tại. Thiếu một mốc, ngày không hợp lệ, đảo thứ tự hoặc chọn quá 366 ngày đều trả HTTP 400 theo `ErrorResponse`.

Khoảng ngày gồm cả ngày đầu và ngày cuối theo `app.events.time-zone` (mặc định Việt Nam). API giữ `from` và `to` theo kỳ đã chọn để tương thích với giao diện hiện có. Số liệu, biểu đồ và CSV chỉ tính đến hết hôm nay. Kỳ hoàn toàn trong tương lai trả tổng bằng 0, các mảng rỗng và CSV chỉ có tiêu đề.

- `grossAmount`: tổng từng Payment `SUCCESS` có `payment_time` trong kỳ; không join dòng vé để tránh nhân doanh thu.
- `refundedBookingAmount`: phần gross thuộc booking hiện có trạng thái `REFUNDED`. Model chưa có lịch sử hoàn một phần/ngày hoàn riêng, nên đây không phải dòng tiền hoàn theo ngày hoàn thực tế.
- `netSales`: gross trừ giá trị thuộc đơn đã hoàn.
- `ticketsSold`: tổng số lượng trong booking `CONFIRMED` có ít nhất một Payment thành công trong kỳ. `EXISTS` tránh đếm lặp khi có nhiều lần thanh toán.
- `recordedPlatformFees`: phí đã lưu trên payout không bị từ chối và được tạo trong kỳ; không tính lại bằng tỷ lệ phí cấu hình hiện tại.
- `paidOutAmount`: net amount của payout `COMPLETED` có `transferred_at` trong kỳ.
- `settlements`: tối đa 100 hồ sơ đối soát tạo trong kỳ, gồm cả hồ sơ bị từ chối để quản trị viên tra cứu. Tổng chỉ số vẫn truy vấn toàn bộ kỳ.

### Chỉ số bổ sung

- `pendingPayout = netSales - recordedPlatformFees - paidOutAmount`. Số dư trong kỳ có thể âm khi tiền chuyển cho Organizer thuộc doanh thu của kỳ trước. Đây là số chênh lệch theo kỳ, không phải số dư lũy kế.
- `comparison.previousFrom` và `comparison.previousTo` xác định kỳ liền trước có cùng số ngày thực tế. Ví dụ, nếu chọn cả tháng 12 và hôm nay là 14/12, kỳ hiện tại tính 01–14/12 và kỳ trước tính 17–30/11.
- `comparison.netSalesChangePercent` và `comparison.platformRevenueChangePercent` lần lượt so sánh `netSales` và `recordedPlatformFees`. Công thức là `(hiện tại - kỳ trước) / kỳ trước × 100`, làm tròn hai chữ số thập phân. Mỗi tỷ lệ trả `null` nếu mẫu số bằng 0. Nếu kỳ hoàn toàn trong tương lai, cả bốn trường của `comparison` đều là `null`.
- `daily[]` giữ khóa `day` và các số tiền cũ, thêm `platformRevenue` theo ngày tạo đối soát. Ngày chỉ có phí vẫn xuất hiện với số tiền bán vé bằng 0. `weekly[]` (thứ Hai đến Chủ nhật) và `monthly[]` dùng hai mốc `from`, `to` giới hạn trong kỳ thực tế. Cả ba mảng chỉ liệt kê mốc có thanh toán thành công hoặc ghi nhận phí. Phí là chỉ số riêng, không cộng vào tổng thanh toán.
- `paymentMethods[]` trả `method`, `netSales` và `transactionCount`. Giao dịch thành công thuộc đơn đã hoàn được tính vào số giao dịch và đóng góp 0 vào doanh thu ròng.
- `eventReconciliations[]` gồm các sự kiện có thanh toán thành công trong kỳ, liên kết qua dòng vé của đơn. Mỗi dòng có `eventId`, `eventName`, `organizerName`, `ticketsSold`, `netGmv`, `platformRevenue`, `paidToOrganizer`, `pendingPayout` và `status`. `netGmv` áp dụng cùng công thức với `netSales`. Số vé của mỗi đơn xác nhận chỉ được cộng một lần. Phí và tiền chuyển áp dụng cùng mốc thời gian với KPI. Nếu một sự kiện chỉ có đối soát mà không bán vé trong kỳ, khoản đối soát đó vẫn vào KPI chung nên tổng các dòng sự kiện có thể khác KPI.

Trạng thái báo cáo được suy ra theo thứ tự dưới đây, không ghi lại vào sự kiện hoặc hồ sơ đối soát.

| Điều kiện | `status` |
|---|---|
| Sự kiện đã hủy | `CANCELLED` |
| Số dư trong kỳ âm | `NEGATIVE_BALANCE` |
| Số dư bằng 0 | `SETTLED` |
| Số dư dương và sự kiện đã hoàn tất | `PENDING_PAYOUT` |
| Số dư dương và sự kiện chưa hoàn tất | `WAITING_EVENT_END` |

### Tải CSV

`GET /api/admin/revenue/export` yêu cầu `type`. Giá trị thiếu hoặc không hợp lệ trả HTTP 400. Tệp `text/csv` có BOM UTF-8, tiêu đề tiếng Việt và thời gian theo múi giờ báo cáo. Các ô văn bản được xử lý dấu phẩy, dấu ngoặc kép và ký tự mở đầu công thức Excel.

- `summary_by_event` xuất toàn bộ các dòng `eventReconciliations`.
- `transaction_details` xuất một dòng cho mỗi thanh toán thành công trong kỳ, gồm mã giao dịch, mã đơn, thời điểm, cổng thanh toán, trạng thái đơn và ba số tiền. Tệp không chứa thông tin liên hệ hoặc nội dung phản hồi từ cổng thanh toán.

Hai tệp trên độc lập với nút xuất CSV theo thời gian đang có ở Frontend.

## Lỗi và kiểm tra

`AdminExceptionHandler` kế thừa `GlobalExceptionHandler` và chỉ áp dụng cho các controller mới. Giữ schema:

```json
{
  "timestamp": "2026-11-13T00:00:00Z",
  "status": 409,
  "error": "Conflict",
  "message": "...",
  "path": "/api/admin/...",
  "validationErrors": null
}
```

401 khi chưa đăng nhập/phiên cũ; 403 sai quyền hoặc CSRF; 400 validation/JSON/param; 404 không tìm thấy; 409 xung đột trạng thái/version/quy tắc; 413 file vượt giới hạn request; 415 sai định dạng; 503 bảo trì/cấu hình vận hành chưa sẵn sàng. Lỗi bất ngờ ở API mới trả thông báo 500 chung, không lộ SQL/stacktrace.

`AdminApiTests` chỉ chạy khi `-Dnatfu.test.database=true`, luôn dùng PostgreSQL riêng ở `127.0.0.1:55439/natfu_ticket_dev_nwte` với user `natfu_verify`; cần nạp `database/natfu_ticket.sql` vào DB thử nghiệm trống. Test không dùng `.env` của nhóm, không gửi mail và phần lớn transaction rollback; hai bài kiểm tra đồng thời có dọn dữ liệu fixture đã commit.

Trên PowerShell, đặt đối số Maven có dấu chấm trong dấu nháy:

```powershell
.\mvnw.cmd --batch-mode --no-transfer-progress "-Dnatfu.test.database=true" test
```

Đừng chạy lệnh này với DB shared được đổi thành test target. Bộ test cũ cũng dùng cổng 55439 khi bật tùy chọn trên.

## Storage khi triển khai

`BANNER_STORAGE_DIR` mặc định `./uploads/banners`, được Git ignore. Khi chạy trên hosting có filesystem tạm thời, gắn storage bền vững hoặc thống nhất chuyển sang object storage trước khi dùng thật. Xóa banner giữ ảnh để tránh làm hỏng banner khác đang tham chiếu cùng ảnh; không xóa file tùy tiện khi đang có tham chiếu.

## Kết quả kiểm tra lần triển khai này

- Sau khi đồng bộ PR #8 từ main (BE `321a096`), 203 bài BE qua, không lỗi. Một bài gọi Cloudinary thật không được bật; 24 bài Admin dùng PostgreSQL thật riêng đều qua, gồm khóa Admin và duyệt sự kiện đồng thời.
- 98 bài trình duyệt qua, gồm 11 bài Admin và các luồng cũ, cả module thông tin cá nhân vừa được nhóm merge (FE `6674f46`).
- FE build production thành công; lint toàn repo FE qua. Lỗi lint cũ ở AccountSidebar.jsx đã được bản cập nhật main của nhóm sửa.
- Bộ test BE được biên dịch/chạy ở bản sao tách biệt. Sau khi migration DB chung được duyệt, đã chạy thêm BE từ thư mục dự án để xác minh khởi động và API đọc rồi dừng; giữ nguyên `.env`.
- Sau khi bạn xác nhận nhóm duyệt, migration đã được commit lên DB development chung ngày 13/11/2026; đã kiểm tra BE khởi động và các API đọc hoạt động. Không chạy bộ test ghi dữ liệu lên DB chung.

DB thử nghiệm trên máy này có container `natfu-admin-test-db`; chạy `docker start natfu-admin-test-db` trước khi chạy lại bộ test DB. Container đã được seed SQL nền và migration Admin; không nạp lại SQL nền lên DB đã có bảng.

Đã đồng bộ PR #8 vào nhánh tính năng ở cả hai repo. Phần handler upload Admin kế thừa handler chung mới của nhóm; cấu hình giới hạn multipart dùng chung được giữ một lần. Các test Cloudinary dùng cấu hình giả/mock, không tải/xóa ảnh trên dịch vụ thật.

## Kiểm tra khi chia PR ngày 14/11/2026

Đã tích hợp main BE `d3ba790` (phần tạo/quản lý sự kiện). Bỏ một khai báo ImageRepository bị lặp trong main để sửa lỗi biên dịch; giữ nguyên phương thức xóa ảnh sự kiện. Các nhánh 14/15/16 lần lượt chạy qua 11/14/20 bài Admin; nhánh 17 chạy toàn bộ 204 bài, 203 qua và một bài Cloudinary thật không bật. Tất cả dùng PostgreSQL riêng, không chạy test ghi dữ liệu lên DB chung.

Khai báo multipart trùng của main được thống nhất ở 5 MB/file và 6 MB/request để giữ hợp đồng upload avatar/banner; ImageController của module sự kiện vẫn tự giới hạn ảnh 3 MB. Migration SQL đã áp dụng vào DB chung vẫn giữ nguyên nội dung và không được chạy lại trong lần chia PR.

## Nhánh tích hợp develop

Luồng làm việc thống nhất ngày 14/11/2026: nhánh tính năng → PR/review → develop → kiểm tra tích hợp → PR/review → main. Cả bốn PR TLCN-14 đến TLCN-17 đều lấy develop làm base. Các nhánh vẫn kế thừa code nên cần review và merge đúng thứ tự 14 → 15 → 16 → 17 bằng Create a merge commit; khi phần trước đã merge, diff PR kế tiếp tự thu gọn. Trước khi phần trước merge, PR sau còn hiển thị cả code các nhiệm vụ trước. Chỉ tạo PR develop → main sau khi nhóm xác nhận bản tích hợp ổn. Các nhiệm vụ mới bắt đầu từ develop đã cập nhật.
