# Thanh toán - Phát hành vé - UC16 - UC17

## Phạm vi đã triển khai

- SePay Sandbox dùng chung một tài khoản ngân hàng CUSTOMER cho demo. Quyền xem đơn, giao dịch và vé vẫn theo tài khoản đăng nhập.
- Lịch sử giao dịch chỉ lọc trạng thái, 4 giao dịch/trang.
- Vé của tôi: tìm tên sự kiện/mã vé, lọc trạng thái, 4 vé/trang và popup chi tiết.
- QR được ký bằng khóa riêng, có claim `qr_token_hash`, hết hạn sau 60 giây. FE chỉ lấy QR khi mở vé và tự thay mã khi hết hạn.
- Gửi email HTML kèm PDF xác nhận sau khi transaction cấp vé commit. Lỗi gửi mail không thay đổi kết quả thanh toán.
- Không thêm chức năng quản trị, hủy sự kiện hay xử lý quét/check-in. `TicketQrService.verifyToken()` là phần dùng để tích hợp check-in sau này.

## Đọc code theo luồng

### Người mua thanh toán

```text
GET /api/bookings/{bookingCode}/payment
  PaymentController.getPaymentInfo()
  -> PaymentService.getPaymentInfo(): kiểm tra chủ đơn, trạng thái và hạn
  -> PaymentGatewaySelector.select("SEPAY")
  -> SePayPaymentGateway.getPaymentInfo(): trả số tiền, mã thanh toán, tài khoản nhận
  -> FE hiển thị QR chuyển khoản và nút Thanh toán

POST /api/bookings/{bookingCode}/payment
  PaymentController.pay()
  -> SePaySandboxService.pay()
  -> SandboxTransferRepository.prepareTransfer(): một operation_key cho một đơn
  -> debitIfNeeded(): mô phỏng tiền ra ở CUSTOMER
  -> creditIfNeeded(): mô phỏng tiền vào NATFU
  -> trả trạng thái đang chờ xác nhận
```

Hai bước chuyển tiền lưu trạng thái riêng. Bước thành công không gửi lại. Nếu timeout thì giữ UNKNOWN và tra cứu giao dịch bằng nội dung riêng; không gửi lại mù. SePay simulate đã được kiểm chứng không chống trùng chỉ bằng header idempotency.

### Xác nhận thanh toán và cấp vé

```text
SePay -> POST /api/payments/sepay/webhook
  SePayWebhookController
  -> PaymentService.processNotification()
  -> PaymentGateway.verifyAndParseWebhook(): HMAC, thời gian, dữ liệu
  -> PaymentConfirmationService.confirmPayment() [transaction DB]
       ghi nhận PaymentReceipt chống trùng
       khóa người mua -> sự kiện -> đơn -> các loại vé theo thứ tự cố định
       kiểm tra tài khoản nhận, số tiền, trạng thái và hạn
       chuyển vé giữ sang vé bán / thử lấy lại vé đã nhả
       lưu Payment SUCCESS
       TicketService.issueTickets(): một vé cho mỗi số lượng đã mua
       cập nhật Booking CONFIRMED
     commit DB
  -> nếu cần hoàn: RefundService.executeRefund() ngoài transaction giữ khóa
  -> trả {"success": true} cho SePay

Sau commit:
  EmailService.sendPaymentConfirmationAsync()
  -> tạo ReceiptData
  -> PDFService.createReceipt()
  -> gửi HTML + PDF
  -> cập nhật trạng thái email trên Booking

FE:
  đọc lại GET /api/bookings/{bookingCode} mỗi 3 giây khi đơn còn PENDING
  -> cập nhật màn hình đã xác nhận / lý do không cấp vé / kết quả hoàn tiền
```

SePay gửi kết quả tới BE, không gửi tới trình duyệt. FE đọc trạng thái đã lưu trong DB. Khi rời trang hoặc đơn hết PENDING thì dừng polling.

Đơn miễn phí được `BookingService.create()` gọi `confirmFreeBooking()` trong transaction đặt vé; không gọi SePay.

### Các nhánh nghiệp vụ

| Tình huống | Kết quả |
| --- | --- |
| Cùng webhook được gửi lại | Xác nhận đã nhận; không phát thêm vé hay hoàn thêm tiền |
| Đúng số tiền, đơn còn hợp lệ | Xác nhận thanh toán và phát đủ vé |
| Thiếu/thừa tiền | Giữ đơn chờ nếu còn hạn; không phát vé; ghi nhận để hỗ trợ xử lý |
| Đơn người mua đã hủy | Giữ trạng thái hủy, không phát vé, hoàn toàn bộ khoản nhận |
| Đơn đã xác nhận nhận thêm một giao dịch mới | Giữ vé đã cấp; hoàn toàn bộ khoản chuyển thêm |
| Chuyển sau hạn đơn | Không phát vé, hoàn toàn bộ khoản nhận |
| Chuyển trước hạn nhưng xác nhận khi vé đã nhả | Thử lấy lại nếu sự kiện/suất diễn còn hợp lệ và đủ tồn kho |
| Không còn đủ vé / sự kiện không hợp lệ | Không cấp vé; yêu cầu hoàn toàn bộ khoản nhận |
| Không xác định được đơn / sai tài khoản nhận | Lưu PaymentReceipt cần kiểm tra; xác nhận đã nhận webhook |
| Hoàn tiền bị từ chối | Lưu FAILED và lỗi; không báo đã hoàn thành |
| Hoàn tiền timeout/chưa rõ kết quả | Lưu NEEDS_REVIEW; không báo thành công hay tự lập yêu cầu mới |

### Hoàn tiền

- `requestRefund()`: tạo một Refund cho một khoản nhận, với business key và idempotency key cố định.
- `executeRefund()`: nhận quyền xử lý bằng cập nhật DB có điều kiện; gọi API hoàn tiền SePay.
- `checkRefund()`: kiểm tra refund theo mã SePay; nếu đã thành công thì hoàn tất các bước mô phỏng còn thiếu.
- `retryRefund()`: gọi lại theo cùng bản ghi/key; DB giới hạn tổng số lần thực hiện tối đa 3.
- `completeRefundTransfer()`: sau khi SePay báo succeeded, mô phỏng tiền ra NATFU rồi tiền vào CUSTOMER, từng bước chống lặp bằng SandboxTransfer.
- Không tạo job tự chạy để kiểm tra/thử lại. Bản ghi cần kiểm tra được giữ trong DB để dev xử lý khi có yêu cầu hỗ trợ; không thêm màn quản trị hay API quản trị.
- Đã kiểm chứng API refund Sandbox không tự sinh hai bút toán ngân hàng; hai bút toán demo là bước riêng, không phải hai lần gọi refund.

### Email/PDF

- Dùng `EmailService` hiện có; thêm `PDFService`, không tạo dịch vụ gửi email thứ hai.
- `AsyncConfig` cấu hình executor nhỏ, có giới hạn; không thêm bảng tác vụ hay job gửi mail.
- Booking lưu `email_status`, bước lỗi PDF/EMAIL, thông báo lỗi và thời gian gửi.
- Người mua chủ động gửi lại từ chi tiết giao dịch; chỉ gửi cho đơn CONFIRMED và tối thiểu 60 giây giữa các lần.
- Gửi lại email không phát hành lại vé.

## Entity và DB

| Thay đổi | Mục đích |
| --- | --- |
| Booking: payment_code | Khớp mã chuyển khoản với đơn, tách khỏi mã đơn dài |
| Booking: các trường email_* | Lưu kết quả gửi, lỗi và giới hạn gửi lại |
| Ticket: issued_index | Unique theo chi tiết đơn + vị trí, chống cấp trùng từng vé |
| PaymentReceipt mới | Lưu từng khoản nhận, kể cả sai số tiền/chưa tìm được đơn |
| Refund mới | Lưu yêu cầu, khóa chống lặp, kết quả và số lần hoàn |
| SandboxTransfer mới | Theo dõi riêng bước trừ/cộng của hai tài khoản demo |

Migration: [V20261119_01__payments_and_tickets.sql](database/migrations/V20261119_01__payments_and_tickets.sql).
Đã áp dụng bổ sung trên DB đang cấu hình, không xóa dữ liệu cũ. Script seed hiện có được bổ sung cùng schema. Không cần chạy lại toàn bộ seed để dùng chức năng.

## API dành cho CUSTOMER

| API | Mục đích |
| --- | --- |
| GET /api/bookings/{code}/payment | Thông tin thanh toán đơn đang chờ |
| POST /api/bookings/{code}/payment | Thực hiện hai bước thanh toán demo |
| GET /api/users/transactions | Lịch sử giao dịch, status/page/size (size tối đa 4) |
| GET /api/users/transactions/{code} | Chi tiết giao dịch và thông tin hoàn tiền |
| POST /api/bookings/{code}/resend-confirmation-email | Yêu cầu gửi lại email |
| GET /api/users/tickets | Vé đã mua, status/q/page/size (size tối đa 4) |
| GET /api/users/tickets/{code} | Chi tiết vé thuộc người đang đăng nhập |
| GET /api/users/tickets/{code}/qr | QR ngắn hạn của vé còn hiệu lực |

Phân quyền tập trung trong SecurityConfig. Chỉ POST /api/payments/sepay/webhook được công khai và miễn CSRF; nội dung phải qua xác thực HMAC.

## Kiểm tra ngày 19/11/2026

- Maven test: 154 test chạy đạt; 88 test có điều kiện đang được bỏ qua. Không coi các test bỏ qua là đã chạy.
- Maven package đạt; BE khởi động trên port 8080 với schema mới.
- FE build và lint đạt.
- SePay thật trong môi trường thử nghiệm: thanh toán hai chiều, webhook HMAC, cấp vé; yêu cầu đồng thời trả 200/409 và chỉ có một cặp bút toán.
- Hoàn tiền thực qua API SePay: `RF-TAMV-VZ8G-EAK3`, 1.050đ, succeeded; đã kiểm tra một bước trừ NATFU và một bước cộng CUSTOMER.
- Gửi lại cùng webhook không tăng số vé/refund. Kiểm tra lại refund đã thành công hai lần không tăng số bút toán.
- Webhook ký hợp lệ giả lập độ trễ: còn tồn kho thì lấy lại và cấp vé; hết tồn kho thì không cấp. Không tìm được giao dịch gốc giữ NEEDS_REVIEW.
- Webhook sai chữ ký bị từ chối; sai tài khoản nhận/không khớp đơn được lưu để kiểm tra.
- Tài khoản khác không đọc QR/giao dịch/thông tin thanh toán hoặc yêu cầu thanh toán/gửi lại email của chủ đơn.
- Tham số trang quá 4/trang âm/trạng thái sai bị từ chối.
- Playwright: desktop 1440px và mobile 390px; popup chi tiết, tối đa 4 mục/trang, không tràn ngang; thử trạng thái rỗng bằng dữ liệu trả về rỗng có kiểm soát để kiểm tra ẩn phân trang.
- QR tự thay sau 60 giây trên trình duyệt.
- Kiểm tra mobile trọn luồng nhấn Thanh toán -> webhook -> FE tự cập nhật -> xem vé mới.
- Email: kiểm tra MIME HTML, dữ liệu động, PDF đính kèm, tiếng Việt trong PDF, lỗi SMTP được lưu và giới hạn gửi lại. Việc nhận email vào hộp thư thực còn tùy địa chỉ người mua và SMTP; các ca demo dùng địa chỉ kiểm thử.

## Link kiểm thử

- http://localhost:5173/ve-cua-toi?tab=tickets
- http://localhost:5173/ve-cua-toi?tab=transactions
- http://localhost:5173/thanh-toan?slug=e2e-thanh-toan-dfaa9b2c05

Giữ SePay CLI đang forward tới http://127.0.0.1:8080/api/payments/sepay/webhook trong lúc test local.


## Danh sách class và method để review

Các file nằm trong package hiện có; DTO không chứa luồng xử lý. Repository dùng Spring Data và @Query.

### Cấu hình

- [AsyncConfig](src/main/java/nhom03/natfuticket/config/AsyncConfig.java): `mailExecutor()`.
- [SePayConfig](src/main/java/nhom03/natfuticket/config/SePayConfig.java): `sePayClient()`.

### Controller

- [PaymentController](src/main/java/nhom03/natfuticket/controller/PaymentController.java): `getPaymentInfo()`, `pay()`, `getMyTransactions()`, `getMyTransaction()`, `resendConfirmationEmail()`.
- [SePayWebhookController](src/main/java/nhom03/natfuticket/controller/SePayWebhookController.java): `receive()`.
- [TicketController](src/main/java/nhom03/natfuticket/controller/TicketController.java): `getMyTickets()`, `getMyTicket()`, `getMyTicketQr()`.

### Service và gateway

- [PDFService](src/main/java/nhom03/natfuticket/service/PDFService.java).
- [PaymentConfirmationService](src/main/java/nhom03/natfuticket/service/PaymentConfirmationService.java).
- [PaymentGateway](src/main/java/nhom03/natfuticket/service/PaymentGateway.java).
- [PaymentGatewaySelector](src/main/java/nhom03/natfuticket/service/PaymentGatewaySelector.java): `select()`.
- [PaymentService](src/main/java/nhom03/natfuticket/service/PaymentService.java).
- [RefundService](src/main/java/nhom03/natfuticket/service/RefundService.java).
- [SandboxGateway](src/main/java/nhom03/natfuticket/service/SandboxGateway.java).
- [SePaySandboxService](src/main/java/nhom03/natfuticket/service/SePaySandboxService.java).
- [TicketQrService](src/main/java/nhom03/natfuticket/service/TicketQrService.java).
- [TicketService](src/main/java/nhom03/natfuticket/service/TicketService.java).
- [PDFServiceImpl](src/main/java/nhom03/natfuticket/service/impl/PDFServiceImpl.java): `createReceipt()`, `cell()`, `money()`, `date()`.
- [PaymentConfirmationServiceImpl](src/main/java/nhom03/natfuticket/service/impl/PaymentConfirmationServiceImpl.java): `confirmPayment()`, `lockBooking()`, `checkBookingEligibility()`, `releaseIfPending()`, `review()`, `requireRefund()`, `saveSuccessfulPayment()`, `confirmFreeBooking()`, `sendEmailAfterCommit()`, `afterCommit()`.
- [PaymentServiceImpl](src/main/java/nhom03/natfuticket/service/impl/PaymentServiceImpl.java): `getPaymentInfo()`, `processNotification()`, `getMyTransactions()`, `getMyTransaction()`, `toItem()`, `parse()`.
- [RefundServiceImpl](src/main/java/nhom03/natfuticket/service/impl/RefundServiceImpl.java): `requestRefund()`, `executeRefund()`, `checkRefund()`, `retryRefund()`, `applyGatewayResult()`.
- [SePayPaymentGateway](src/main/java/nhom03/natfuticket/service/impl/SePayPaymentGateway.java): `provider()`, `getPaymentInfo()`, `verifyAndParseWebhook()`, `refund()`, `getRefund()`, `findTransaction()`, `createIncomingTransfer()`, `createOutgoingTransfer()`, `simulate()`, `findTransfer()`.
- [SePaySandboxServiceImpl](src/main/java/nhom03/natfuticket/service/impl/SePaySandboxServiceImpl.java): `pay()`, `completeRefundTransfer()`, `debitIfNeeded()`, `creditIfNeeded()`, `saveStepResult()`.
- [TicketQrServiceImpl](src/main/java/nhom03/natfuticket/service/impl/TicketQrServiceImpl.java): `createReferenceHash()`, `createToken()`, `verifyToken()`.
- [TicketServiceImpl](src/main/java/nhom03/natfuticket/service/impl/TicketServiceImpl.java): `issueTickets()`, `getMyTickets()`, `getMyTicket()`, `getQr()`, `findOwnedTicket()`, `validateQrEligibility()`, `resolveDisplayStatus()`, `toSummary()`.

### Entity mới

- [PaymentReceipt](src/main/java/nhom03/natfuticket/entity/PaymentReceipt.java).
- [Refund](src/main/java/nhom03/natfuticket/entity/Refund.java).
- [SandboxTransfer](src/main/java/nhom03/natfuticket/entity/SandboxTransfer.java).

### Repository và projection

- [PaymentReceiptRepository](src/main/java/nhom03/natfuticket/repository/PaymentReceiptRepository.java).
- [PaymentRepository](src/main/java/nhom03/natfuticket/repository/PaymentRepository.java).
- [RefundRepository](src/main/java/nhom03/natfuticket/repository/RefundRepository.java).
- [RefundSummaryRow](src/main/java/nhom03/natfuticket/repository/RefundSummaryRow.java).
- [SandboxTransferRepository](src/main/java/nhom03/natfuticket/repository/SandboxTransferRepository.java).
- [TicketStatusCountRow](src/main/java/nhom03/natfuticket/repository/TicketStatusCountRow.java).
- [TransactionDetailRow](src/main/java/nhom03/natfuticket/repository/TransactionDetailRow.java).
- [TransactionHistoryRepository](src/main/java/nhom03/natfuticket/repository/TransactionHistoryRepository.java).
- [TransactionHistoryRow](src/main/java/nhom03/natfuticket/repository/TransactionHistoryRow.java).

### DTO request/response

- [PaymentNotification](src/main/java/nhom03/natfuticket/dto/PaymentNotification.java): `PaymentNotification()`.
- [PaymentResult](src/main/java/nhom03/natfuticket/dto/PaymentResult.java): `PaymentResult()`.
- [ReceiptData](src/main/java/nhom03/natfuticket/dto/ReceiptData.java): `ReceiptData()`, `Item()`.
- [RefundCommand](src/main/java/nhom03/natfuticket/dto/RefundCommand.java): `RefundCommand()`.
- [RefundResult](src/main/java/nhom03/natfuticket/dto/RefundResult.java): `RefundResult()`.
- [SandboxTransferRequest](src/main/java/nhom03/natfuticket/dto/SandboxTransferRequest.java): `SandboxTransferRequest()`.
- [SandboxTransferResult](src/main/java/nhom03/natfuticket/dto/SandboxTransferResult.java): `SandboxTransferResult()`.
- [PaymentHistoryRequest](src/main/java/nhom03/natfuticket/dto/request/PaymentHistoryRequest.java): `PaymentHistoryRequest()`.
- [SePayWebhookRequest](src/main/java/nhom03/natfuticket/dto/request/SePayWebhookRequest.java): `SePayWebhookRequest()`.
- [TicketSearchRequest](src/main/java/nhom03/natfuticket/dto/request/TicketSearchRequest.java): `TicketSearchRequest()`.
- [PaymentDetailResponse](src/main/java/nhom03/natfuticket/dto/response/PaymentDetailResponse.java): `PaymentDetailResponse()`, `RefundInfo()`.
- [PaymentHistoryResponse](src/main/java/nhom03/natfuticket/dto/response/PaymentHistoryResponse.java): `PaymentHistoryResponse()`, `Item()`.
- [PaymentInfoResponse](src/main/java/nhom03/natfuticket/dto/response/PaymentInfoResponse.java): `PaymentInfoResponse()`.
- [SandboxPaymentResponse](src/main/java/nhom03/natfuticket/dto/response/SandboxPaymentResponse.java): `SandboxPaymentResponse()`.
- [TicketDetailResponse](src/main/java/nhom03/natfuticket/dto/response/TicketDetailResponse.java): `TicketDetailResponse()`.
- [TicketPageResponse](src/main/java/nhom03/natfuticket/dto/response/TicketPageResponse.java): `TicketPageResponse()`.
- [TicketQrResponse](src/main/java/nhom03/natfuticket/dto/response/TicketQrResponse.java): `TicketQrResponse()`.
- [TicketSummaryResponse](src/main/java/nhom03/natfuticket/dto/response/TicketSummaryResponse.java): `TicketSummaryResponse()`.

### BE: file hiện có được sửa

- [database/natfuticket_test.sql](database/natfuticket_test.sql).
- [pom.xml](pom.xml).
- [src/main/java/nhom03/natfuticket/dto/response/BookingResponse.java](src/main/java/nhom03/natfuticket/dto/response/BookingResponse.java).
- [src/main/java/nhom03/natfuticket/entity/Booking.java](src/main/java/nhom03/natfuticket/entity/Booking.java).
- [src/main/java/nhom03/natfuticket/entity/Ticket.java](src/main/java/nhom03/natfuticket/entity/Ticket.java).
- [src/main/java/nhom03/natfuticket/repository/BookingPaymentRow.java](src/main/java/nhom03/natfuticket/repository/BookingPaymentRow.java).
- [src/main/java/nhom03/natfuticket/repository/BookingRepository.java](src/main/java/nhom03/natfuticket/repository/BookingRepository.java).
- [src/main/java/nhom03/natfuticket/repository/TicketRepository.java](src/main/java/nhom03/natfuticket/repository/TicketRepository.java).
- [src/main/java/nhom03/natfuticket/repository/TicketTypeRepository.java](src/main/java/nhom03/natfuticket/repository/TicketTypeRepository.java).
- [src/main/java/nhom03/natfuticket/security/SecurityConfig.java](src/main/java/nhom03/natfuticket/security/SecurityConfig.java).
- [src/main/java/nhom03/natfuticket/service/EmailService.java](src/main/java/nhom03/natfuticket/service/EmailService.java).
- [src/main/java/nhom03/natfuticket/service/TicketReservationService.java](src/main/java/nhom03/natfuticket/service/TicketReservationService.java).
- [src/main/java/nhom03/natfuticket/service/impl/BookingServiceImpl.java](src/main/java/nhom03/natfuticket/service/impl/BookingServiceImpl.java).
- [src/main/java/nhom03/natfuticket/service/impl/EmailServiceImpl.java](src/main/java/nhom03/natfuticket/service/impl/EmailServiceImpl.java).
- [src/main/java/nhom03/natfuticket/service/impl/TicketReservationServiceImpl.java](src/main/java/nhom03/natfuticket/service/impl/TicketReservationServiceImpl.java).
- [src/test/java/nhom03/natfuticket/service/EmailServiceTests.java](src/test/java/nhom03/natfuticket/service/EmailServiceTests.java).

### FE: file thêm/sửa

- `package-lock.json`.
- `package.json`.
- `src/App.jsx`.
- `src/components/booking/BookingDetails.jsx`.
- `src/components/common/Icon.jsx`.
- `src/hooks/useMyTickets.js`.
- `src/hooks/useTicketQr.js`.
- `src/hooks/useTransactions.js`.
- `src/pages/MyTicketsPage/TicketCard.jsx`.
- `src/pages/MyTicketsPage/TicketDashboard.jsx`.
- `src/pages/MyTicketsPage/TicketQRModal.jsx`.
- `src/pages/MyTicketsPage/TransactionCard.jsx`.
- `src/pages/MyTicketsPage/TransactionDetailsModal.jsx`.
- `src/pages/MyTicketsPage/TransactionsPanel.jsx`.
- `src/pages/MyTicketsPage/index.jsx`.
- `src/services/payments.js`.
- `src/services/tickets.js`.
- `src/styles/generated/thanh_toan.css`.
- `src/styles/generated/ve_cua_toi.css`.

Tài khoản CUSTOMER demo đã được cộng 2.000.000đ giả lập để kiểm thử các mức giá vé thông thường. Đây là dữ liệu mô phỏng SePay, không phải tiền thật.
