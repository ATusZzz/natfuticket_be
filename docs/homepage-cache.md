# Cache Redis cho trang chủ NATFU Ticket

PostgreSQL vẫn là nguồn dữ liệu chính. Service chỉ lưu DTO công khai của bốn truy vấn sau bằng StringRedisTemplate hiện có. Các bộ lọc khác và dữ liệu tài khoản không dùng cache này.

| GET | Hậu tố khóa | TTL tối đa mặc định |
| --- | --- | --- |
| `/api/categories` | `categories` | 30 phút |
| `/api/banners?source=events` | `banners` | 5 phút |
| `/api/events?featured=true&upcoming=true&bookable=true&page=0&size=4` | `featured` | 30 giây |
| `/api/events?upcoming=true&bookable=true&page=0&size=4` | `upcoming` | 30 giây |

## Khi dữ liệu thay đổi

| Thao tác thành công | Khóa bị xóa sau khi commit |
| --- | --- |
| Admin chọn, gỡ, sắp xếp banner | banners |
| Duyệt xuất bản hoặc hủy sự kiện đã xuất bản | banners, featured, upcoming |
| Thêm, đổi tên, đổi slug, ẩn, hiện hoặc xóa danh mục qua JPA | categories |
| Loại vé chuyển từ còn sang hết hoặc ngược lại | featured, upcoming |

`CategoryCacheListener` theo dõi thay đổi từng entity. SQL trực tiếp và cập nhật hàng loạt bỏ qua callback của JPA. Khi dùng truy vấn ghi hàng loạt trong ứng dụng, gọi `invalidateAfterCommit(Section.CATEGORIES)` trong transaction. Nếu sửa ngoài ứng dụng, danh mục có thể còn cũ đến khi hết TTL. Việc tạo và sửa sự kiện vẫn kiểm tra trạng thái danh mục trực tiếp trong DB.

Rollback giữ nguyên cache. Khi bổ sung luồng ghi làm thay đổi dữ liệu công khai, gọi `HomepageCacheService.invalidateAfterCommit` trong transaction ghi và chọn đúng nhóm khóa. Khi kiểm tra vé lúc đặt, vẫn dùng nghiệp vụ giữ vé hiện có.

Khi chưa có dữ liệu, một request giữ khóa tạm tối đa 3 giây. Các request khác chờ ngắn rồi có thể đọc DB. Redis chỉ nhận kết quả nếu mã giữ khóa còn khớp, tránh ghi lại kết quả truy vấn cũ sau khi Admin cập nhật. TTL giảm ngẫu nhiên tối đa 5% để tránh nhiều khóa hết hạn cùng lúc. Danh sách sự kiện còn được giới hạn theo giờ bắt đầu của sự kiện đầu tiên.

## Cấu hình và giới hạn

- `HOMEPAGE_CACHE_ENABLED=true`. Đặt thành `false` và khởi động lại BE để bỏ qua cache trang chủ. Khi bật lại ngay sau khi thay đổi dữ liệu, dùng prefix mới hoặc chờ khóa cũ hết hạn.
- `HOMEPAGE_CACHE_PREFIX=natfu:home:v1`. Ví dụ khóa đầy đủ là `natfu:home:v1:banners`. Dùng prefix riêng cho mỗi môi trường nếu dùng chung Redis. Các máy BE phục vụ cùng dữ liệu cần dùng chung prefix và Redis.
- `HOMEPAGE_CACHE_BANNER_TTL=5m`, `HOMEPAGE_CACHE_EVENT_TTL=30s`. Thay đổi theo thời gian như mở bán, hết hạn banner hoặc sửa trực tiếp bằng SQL có thể chỉ hiển thị khi hết TTL.
- `HOMEPAGE_CACHE_CATEGORY_TTL=30m` áp dụng cho mọi nơi gọi `GET /api/categories`. Đặt `0s` để bỏ qua cache danh mục.
- `HOMEPAGE_CACHE_TIMEOUT=200ms` giới hạn thời gian chờ mỗi thao tác cache. Khi Redis lỗi hoặc quá hạn, BE đọc DB và tạm bỏ qua cache 5 giây. Nếu xóa thất bại, máy BE đó thử xóa lại trước khi dùng khóa. Máy khác có thể thấy dữ liệu cũ đến khi khóa bị xóa hoặc hết TTL. Cơ chế dự phòng này chỉ áp dụng cho cache trang chủ.

## Kiểm tra cục bộ

Từ thư mục BE với JDK 21, chạy unit test bằng PowerShell.

```powershell
.\mvnw.cmd "-Dtest=HomepageCacheServiceTests" test
```

Kiểm thử tích hợp cần PostgreSQL tạm trên loopback cổng 55482 với DB `natfu_ticket_dev_nwte`, user `natfu_verify`, mật khẩu trống và dữ liệu mẫu từ `database/natfu_ticket.sql`. Dùng Redis tạm cổng 56382. Test dùng prefix ngẫu nhiên. Chỉ dùng dịch vụ cô lập trên máy cá nhân.

```powershell
.\mvnw.cmd "-Dnatfu.test.homecache=true" "-Dnatfu.test.pgport=55482" "-Dnatfu.test.redisport=56382" "-Dtest=HomepageCacheIntegrationTests" test
```

## Kết quả đo trên máy phát triển

So với BE develop `3048294`, cùng dữ liệu mẫu, HTTP tuần tự qua loopback, bật log SQL ở cả hai bản. Gọi mỗi API 120 lần xen kẽ, bỏ 20 lần đầu khi tính độ trễ. Mỗi ô dưới đây là trung vị / p95, đơn vị ms.

| API | Trước | Sau | Giảm trung vị |
| --- | --- | --- | --- |
| Banner | 8,87 / 12,36 | 7,78 / 11,08 | 12,3% |
| Nổi bật | 12,91 / 16,80 | 9,49 / 14,11 | 26,5% |
| Sắp diễn ra | 13,59 / 17,76 | 9,35 / 12,42 | 31,2% |

Trong 360 request mỗi bản, tất cả trả HTTP 200 và nội dung phản hồi khớp theo từng API. Bản mới có 3 lần nạp đầu và 357 lần dùng lại dữ liệu (99,2%). Số câu SQL Hibernate bắt đầu bằng `WITH matched_events` giảm từ 480 xuống 4. Vẫn có 360 truy vấn kiểm tra cấu hình hệ thống mỗi bản. Số liệu này không bao gồm truy vấn banner qua JDBC hay tổng số SQL toàn ứng dụng.

Tạm dừng Redis trong 9 request, cả 9 vẫn trả dữ liệu khớp. Request đầu mất khoảng 222 ms do chờ timeout. Sau khi khôi phục Redis và hết thời gian chờ, cả 9 request kiểm tra tiếp theo đều dùng cache.

Kết quả đạt mục tiêu trúng cache 90% trong phép đo lặp ngắn, chưa đạt mục tiêu giảm 50% trung vị. Chưa đo tải đồng thời hoặc lưu lượng thực tế.
