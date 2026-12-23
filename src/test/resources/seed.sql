-- Run only on a fresh integration database with psql -v ON_ERROR_STOP=1 -f src/test/resources/seed.sql.
-- Keep the schema, admin, categories and settings in the application SQL.
\set ON_ERROR_STOP on
DO $guard$
BEGIN
    IF to_regclass('public.accounts') IS NOT NULL THEN
        RAISE EXCEPTION 'Integration tests require a fresh database';
    END IF;
END $guard$;

SET natfu.skip_demo = 'on';
\ir ../../../database/natfu_ticket.sql
RESET natfu.skip_demo;

BEGIN;
SET LOCAL TIME ZONE 'UTC';

-- Tests address accounts, events and bookings by fixed IDs. Show dates follow the test clock.
INSERT INTO accounts (account_id, email, password_hash, role, is_active, is_email_verified, session_version, created_at) VALUES
    (2, 'organizer1@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'ORGANIZER', TRUE, TRUE, 0, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (3, 'organizer2@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'ORGANIZER', TRUE, TRUE, 0, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (4, 'customer4@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'CUSTOMER', TRUE, TRUE, 1, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (5, 'customer5@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'CUSTOMER', TRUE, TRUE, 0, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (7, 'locked@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'CUSTOMER', FALSE, TRUE, 0, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (8, 'unverified@natfu.test', '$2a$10$Q/xIGwV.cbsFSMNGhrYgPORCtUx4qA1l6NeuqpDEA2JiY68YShJ5m', 'CUSTOMER', TRUE, FALSE, 0, CURRENT_TIMESTAMP - INTERVAL '90 days');

INSERT INTO users (user_id, account_id, full_name, phone, avatar_image_id, date_of_birth, gender, created_at) VALUES
    (2, 2, 'Ban tổ chức NATFU Music', '0900000002', NULL, NULL, 'OTHER', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (3, 3, 'Ban tổ chức Acoustic Việt', '0900000003', NULL, NULL, 'OTHER', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (4, 4, 'Nguyễn Hoàng Phúc', '0900000004', NULL, '2005-03-20', 'MALE', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (5, 5, 'Nguyễn Thị Mai Anh', '0900000005', NULL, '1998-07-15', 'FEMALE', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (7, 7, 'Khách hàng bị khóa', '0900000007', NULL, NULL, 'OTHER', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (8, 8, 'Khách hàng chưa xác thực', '0900000008', NULL, NULL, 'OTHER', CURRENT_TIMESTAMP - INTERVAL '90 days');

INSERT INTO venues (venue_id, name, address, city, capacity, latitude, longitude) VALUES
    (1, 'Sân vận động Quốc gia Mỹ Đình', 'Lê Đức Thọ, Nam Từ Liêm, Hà Nội', 'Hà Nội', 35000, 21.0206, 105.7636),
    (2, 'Nhà hát Hòa Bình', '240 Đường 3 Tháng 2, TP. Hồ Chí Minh', 'TP. Hồ Chí Minh', 2000, 10.7769, 106.6762),
    (3, 'Cung Thể thao Tiên Sơn', 'Đường Phan Đăng Lưu, Đà Nẵng', 'Đà Nẵng', 1000, 16.0301, 108.2215),
    (4, 'Không gian văn hóa Cao Nguyên', 'Đường Trần Phú, Đà Lạt, Lâm Đồng', 'Lâm Đồng', 500, 11.9404, 108.4583),
    (5, 'Quảng trường Sông Hậu', 'Đường Sông Hậu, Cần Thơ', 'Cần Thơ', 3000, 10.0452, 105.7469);

INSERT INTO events (event_id, organizer_id, category_id, title, slug, thumbnail_url, start_date, end_date, status, is_featured, created_at) VALUES
    (1, 2, 1, 'NATFU Live Concert', 'natfu-live-concert', 'https://res.cloudinary.com/demo/image/upload/sample.jpg', CURRENT_TIMESTAMP + INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '8 days 4 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (2, 3, 7, 'Đêm nhạc Acoustic Việt', 'dem-nhac-acoustic-viet', 'https://res.cloudinary.com/demo/image/upload/cld-sample-2.jpg', CURRENT_TIMESTAMP + INTERVAL '21 days', CURRENT_TIMESTAMP + INTERVAL '21 days 3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (3, 2, 4, 'Workshop Backend & ORM', 'workshop-backend-orm', 'https://res.cloudinary.com/demo/image/upload/cld-sample-3.jpg', CURRENT_TIMESTAMP + INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '30 days 3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (4, 4, 1, 'Sự kiện đang soạn', 'su-kien-dang-soan', NULL, NULL, NULL, 'DRAFT', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (5, 4, 4, 'Workshop Spring Boot chờ duyệt', 'workshop-spring-boot-cho-duyet', 'https://res.cloudinary.com/demo/image/upload/cld-sample-4.jpg', CURRENT_TIMESTAMP + INTERVAL '45 days', CURRENT_TIMESTAMP + INTERVAL '45 days 3 hours', 'PENDING_REVIEW', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (6, 5, 5, 'Triển lãm mẫu bị từ chối', 'trien-lam-mau-bi-tu-choi', 'https://res.cloudinary.com/demo/image/upload/cld-sample-5.jpg', CURRENT_TIMESTAMP + INTERVAL '60 days', CURRENT_TIMESTAMP + INTERVAL '60 days 3 hours', 'REJECTED', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (7, 2, 6, 'Lễ hội đã hủy', 'le-hoi-da-huy', 'https://res.cloudinary.com/demo/image/upload/sample.jpg', CURRENT_TIMESTAMP + INTERVAL '10 days', CURRENT_TIMESTAMP + INTERVAL '10 days 3 hours', 'CANCELLED', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (8, 2, 1, 'Concert đã kết thúc', 'concert-da-ket-thuc', 'https://res.cloudinary.com/demo/image/upload/sample.jpg', CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP - INTERVAL '30 days' + INTERVAL '3 hours', 'COMPLETED', FALSE, CURRENT_TIMESTAMP - INTERVAL '90 days');

INSERT INTO shows (show_id, event_id, venue_id, show_name, start_time, end_time, status) VALUES
    (1, 1, 1, 'NATFU Live Concert - Đêm 1', CURRENT_TIMESTAMP + INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '7 days 4 hours', 'SCHEDULED'),
    (2, 1, 1, 'NATFU Live Concert - Đêm 2', CURRENT_TIMESTAMP + INTERVAL '8 days', CURRENT_TIMESTAMP + INTERVAL '8 days 4 hours', 'SCHEDULED'),
    (3, 2, 2, 'Acoustic Việt - Suất tối', CURRENT_TIMESTAMP + INTERVAL '21 days', CURRENT_TIMESTAMP + INTERVAL '21 days 3 hours', 'SCHEDULED'),
    (4, 3, 3, 'Workshop Backend & ORM', CURRENT_TIMESTAMP + INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '30 days 3 hours', 'SCHEDULED'),
    (5, 5, 2, 'Workshop Spring Boot', CURRENT_TIMESTAMP + INTERVAL '45 days', CURRENT_TIMESTAMP + INTERVAL '45 days 3 hours', 'SCHEDULED'),
    (6, 6, 3, 'Triển lãm nghệ thuật', CURRENT_TIMESTAMP + INTERVAL '60 days', CURRENT_TIMESTAMP + INTERVAL '60 days 3 hours', 'SCHEDULED'),
    (7, 7, 3, 'Lễ hội đã hủy', CURRENT_TIMESTAMP + INTERVAL '10 days', CURRENT_TIMESTAMP + INTERVAL '10 days 3 hours', 'CANCELLED'),
    (8, 8, 2, 'Concert đã kết thúc', CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP - INTERVAL '30 days' + INTERVAL '3 hours', 'COMPLETED');

INSERT INTO images (image_id, event_id, image_url, image_public_id, type, created_at) VALUES
    (1, 1, 'https://res.cloudinary.com/demo/image/upload/sample.jpg', 'sample', 'BANNER', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (2, 1, 'https://res.cloudinary.com/demo/image/upload/cld-sample-2.jpg', 'cld-sample-2', 'POSTER', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (3, 2, 'https://res.cloudinary.com/demo/image/upload/cld-sample-3.jpg', 'cld-sample-3', 'GALLERY', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (4, 1, 'https://res.cloudinary.com/demo/image/upload/cld-sample-4.jpg', 'cld-sample-4', 'GALLERY', CURRENT_TIMESTAMP - INTERVAL '90 days'),
    (6, NULL, 'https://res.cloudinary.com/demo/image/upload/woman.jpg', 'woman', 'AVATAR', CURRENT_TIMESTAMP - INTERVAL '90 days');

UPDATE users SET avatar_image_id = 6 WHERE user_id = 5;

INSERT INTO ticket_types (ticket_type_id, show_id, name, description, price, total_quantity, sold_quantity, max_per_order, sale_start_at, sale_end_at) VALUES
    (1, 1, 'GA Standing', 'Khu vực đứng phổ thông.', 800000, 20000, 1, 8, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '6 days'),
    (2, 1, 'Fanzone VIP', 'Khu vực gần sân khấu.', 1800000, 5000, 2, 4, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '6 days'),
    (3, 1, 'VVIP Diamond', 'Ghế ngồi cao cấp.', 3500000, 500, 0, 2, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '6 days'),
    (4, 2, 'GA Đêm 2', 'Vé cho suất diễn thứ hai.', 800000, 20000, 0, 8, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '7 days'),
    (5, 3, 'Acoustic hạng A', 'Ghế ngồi tại nhà hát.', 1200000, 1000, 1, 4, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '20 days'),
    (6, 4, 'Workshop tiêu chuẩn', 'Loại vé mẫu đã bán hết.', 100000, 2, 2, 2, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '29 days'),
    (7, 5, 'Workshop chờ duyệt', 'Chưa được mở bán công khai.', 300000, 300, 0, 4, CURRENT_TIMESTAMP + INTERVAL '1 days', CURRENT_TIMESTAMP + INTERVAL '44 days'),
    (8, 6, 'Triển lãm tiêu chuẩn', 'Sự kiện chưa được duyệt.', 200000, 300, 0, 4, CURRENT_TIMESTAMP + INTERVAL '1 days', CURRENT_TIMESTAMP + INTERVAL '59 days'),
    (9, 7, 'Vé lễ hội', 'Sự kiện đã hủy, không được tiếp tục bán.', 650000, 1000, 1, 4, CURRENT_TIMESTAMP - INTERVAL '40 days', CURRENT_TIMESTAMP + INTERVAL '9 days'),
    (10, 8, 'Concert tiêu chuẩn', 'Vé sự kiện đã kết thúc.', 690000, 1500, 2, 4, CURRENT_TIMESTAMP - INTERVAL '60 days', CURRENT_TIMESTAMP - INTERVAL '31 days'),
    (11, 3, 'Vé mời miễn phí', 'Hạng vé có giá 0 để kiểm tra bộ lọc miễn phí.', 0, 20, 0, 2, CURRENT_TIMESTAMP - INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '20 days');

-- Bổ sung dữ liệu trang chủ: nhiều danh mục, khu vực, vé miễn phí/có phí.
-- Ngày tương đối để các sự kiện sắp tới vẫn dùng được khi chạy lại script.
INSERT INTO events (event_id, organizer_id, category_id, title, slug, thumbnail_url, start_date, end_date, status, is_featured, created_at) VALUES
    (9, 2, 2, 'Chạy bộ Bình Minh 5K', 'chay-bo-binh-minh-5k', 'https://res.cloudinary.com/demo/image/upload/cld-sample-3.jpg', CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP + INTERVAL '2 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (10, 3, 3, 'Kịch Đêm Trăng', 'kich-dem-trang', 'https://res.cloudinary.com/demo/image/upload/cld-sample.jpg', CURRENT_TIMESTAMP + INTERVAL '4 days', CURRENT_TIMESTAMP + INTERVAL '4 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (11, 2, 5, 'Sắc Màu Đương Đại', 'sac-mau-duong-dai', 'https://res.cloudinary.com/demo/image/upload/sample.jpg', CURRENT_TIMESTAMP + INTERVAL '5 days', CURRENT_TIMESTAMP + INTERVAL '5 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (12, 3, 6, 'Lễ hội Hương Vị Việt', 'le-hoi-huong-vi-viet', 'https://res.cloudinary.com/demo/image/upload/cld-sample-4.jpg', CURRENT_TIMESTAMP + INTERVAL '9 days', CURRENT_TIMESTAMP + INTERVAL '9 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (13, 2, 4, 'Workshop Nhiếp Ảnh Đường Phố', 'workshop-nhiep-anh-duong-pho', 'https://res.cloudinary.com/demo/image/upload/cld-sample-2.jpg', CURRENT_TIMESTAMP + INTERVAL '12 days', CURRENT_TIMESTAMP + INTERVAL '12 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (14, 2, 1, 'Giai Điệu Thành Phố', 'giai-dieu-thanh-pho', 'https://res.cloudinary.com/demo/image/upload/cld-sample.jpg', CURRENT_TIMESTAMP + INTERVAL '15 days', CURRENT_TIMESTAMP + INTERVAL '15 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (15, 3, 7, 'Acoustic Mộc - Giai Điệu Cao Nguyên', 'acoustic-moc-giai-dieu-cao-nguyen', 'https://res.cloudinary.com/demo/image/upload/cld-sample-2.jpg', CURRENT_TIMESTAMP + INTERVAL '18 days', CURRENT_TIMESTAMP + INTERVAL '18 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (16, 2, 2, 'Ngày Hội Cầu Lông', 'ngay-hoi-cau-long', 'https://res.cloudinary.com/demo/image/upload/cld-sample-3.jpg', CURRENT_TIMESTAMP + INTERVAL '24 days', CURRENT_TIMESTAMP + INTERVAL '24 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (17, 3, 5, 'Triển Lãm Ánh Sáng', 'trien-lam-anh-sang', 'https://res.cloudinary.com/demo/image/upload/sample.jpg', CURRENT_TIMESTAMP + INTERVAL '35 days', CURRENT_TIMESTAMP + INTERVAL '35 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (18, 3, 6, 'Không Gian Ẩm Thực Miền Tây', 'khong-gian-am-thuc-mien-tay', 'https://res.cloudinary.com/demo/image/upload/cld-sample-4.jpg', CURRENT_TIMESTAMP + INTERVAL '40 days', CURRENT_TIMESTAMP + INTERVAL '40 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (19, 2, 1, 'Giai Điệu Mùa Thu', 'giai-dieu-mua-thu', 'https://res.cloudinary.com/demo/image/upload/cld-sample.jpg', CURRENT_TIMESTAMP - INTERVAL '10 days', CURRENT_TIMESTAMP - INTERVAL '10 days' + INTERVAL '3 hours', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days'),
    (20, 3, 3, 'Sân Khấu Cuối Tuần', 'san-khau-cuoi-tuan', 'https://res.cloudinary.com/demo/image/upload/cld-sample-5.jpg', CURRENT_TIMESTAMP + INTERVAL '3 days', CURRENT_TIMESTAMP + INTERVAL '3 days' + INTERVAL '3 hours', 'PUBLISHED', FALSE, CURRENT_TIMESTAMP - INTERVAL '30 days');

INSERT INTO shows (show_id, event_id, venue_id, show_name, start_time, end_time, status) VALUES
    (9, 9, 1, 'Chạy bộ Bình Minh 5K - Suất chính', CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP + INTERVAL '2 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (10, 10, 2, 'Kịch Đêm Trăng - Suất chính', CURRENT_TIMESTAMP + INTERVAL '4 days', CURRENT_TIMESTAMP + INTERVAL '4 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (11, 11, 3, 'Sắc Màu Đương Đại - Suất chính', CURRENT_TIMESTAMP + INTERVAL '5 days', CURRENT_TIMESTAMP + INTERVAL '5 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (12, 12, 5, 'Lễ hội Hương Vị Việt - Suất chính', CURRENT_TIMESTAMP + INTERVAL '9 days', CURRENT_TIMESTAMP + INTERVAL '9 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (13, 13, 2, 'Workshop Nhiếp Ảnh Đường Phố - Suất chính', CURRENT_TIMESTAMP + INTERVAL '12 days', CURRENT_TIMESTAMP + INTERVAL '12 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (14, 14, 1, 'Giai Điệu Thành Phố - Suất chính', CURRENT_TIMESTAMP + INTERVAL '15 days', CURRENT_TIMESTAMP + INTERVAL '15 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (15, 15, 4, 'Acoustic Mộc - Giai Điệu Cao Nguyên - Suất chính', CURRENT_TIMESTAMP + INTERVAL '18 days', CURRENT_TIMESTAMP + INTERVAL '18 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (16, 16, 3, 'Ngày Hội Cầu Lông - Suất chính', CURRENT_TIMESTAMP + INTERVAL '24 days', CURRENT_TIMESTAMP + INTERVAL '24 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (17, 17, 2, 'Triển Lãm Ánh Sáng - Suất chính', CURRENT_TIMESTAMP + INTERVAL '35 days', CURRENT_TIMESTAMP + INTERVAL '35 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (18, 18, 5, 'Không Gian Ẩm Thực Miền Tây - Suất chính', CURRENT_TIMESTAMP + INTERVAL '40 days', CURRENT_TIMESTAMP + INTERVAL '40 days' + INTERVAL '3 hours', 'SCHEDULED'),
    (19, 19, 1, 'Giai Điệu Mùa Thu - Suất chính', CURRENT_TIMESTAMP - INTERVAL '10 days', CURRENT_TIMESTAMP - INTERVAL '10 days' + INTERVAL '3 hours', 'COMPLETED'),
    (20, 20, 2, 'Sân Khấu Cuối Tuần - Suất chính', CURRENT_TIMESTAMP + INTERVAL '3 days', CURRENT_TIMESTAMP + INTERVAL '3 days' + INTERVAL '3 hours', 'CANCELLED');

INSERT INTO ticket_types (ticket_type_id, show_id, name, description, price, total_quantity, sold_quantity, max_per_order, sale_start_at, sale_end_at) VALUES
    (12, 9, 'Vé miễn phí', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 0, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '2 days' - INTERVAL '1 hour'),
    (13, 10, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 220000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '4 days' - INTERVAL '1 hour'),
    (14, 11, 'Vé miễn phí', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 0, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '5 days' - INTERVAL '1 hour'),
    (15, 12, 'Vé miễn phí', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 0, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '9 days' - INTERVAL '1 hour'),
    (16, 13, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 350000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '12 days' - INTERVAL '1 hour'),
    (17, 14, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 450000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '15 days' - INTERVAL '1 hour'),
    (18, 15, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 280000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '18 days' - INTERVAL '1 hour'),
    (19, 16, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 150000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '24 days' - INTERVAL '1 hour'),
    (20, 17, 'Vé miễn phí', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 0, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '35 days' - INTERVAL '1 hour'),
    (21, 18, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 90000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '40 days' - INTERVAL '1 hour'),
    (22, 19, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 300000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP - INTERVAL '10 days' - INTERVAL '1 hour'),
    (23, 20, 'Vé tiêu chuẩn', 'Dữ liệu test tìm kiếm và bộ lọc sự kiện.', 180000, 300, 0, 4, CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP + INTERVAL '3 days' - INTERVAL '1 hour');

UPDATE events SET end_date = CURRENT_TIMESTAMP + INTERVAL '31 days 3 hours' WHERE event_id = 3;

INSERT INTO shows (show_id, event_id, venue_id, show_name, start_time, end_time, status) VALUES
    (21, 1, 2, 'NATFU Live Concert - Suất đã hủy', CURRENT_TIMESTAMP + INTERVAL '9 days', CURRENT_TIMESTAMP + INTERVAL '9 days 3 hours', 'CANCELLED'),
    (22, 3, 3, 'Workshop Backend & ORM - Suất bổ sung', CURRENT_TIMESTAMP + INTERVAL '31 days', CURRENT_TIMESTAMP + INTERVAL '31 days 3 hours', 'SCHEDULED');

INSERT INTO images (image_id, event_id, image_url, image_public_id, type) VALUES
    (7, NULL, 'https://res.cloudinary.com/demo/image/upload/face_left.jpg', 'face_left', 'AVATAR'),
    (8, NULL, 'https://res.cloudinary.com/demo/image/upload/face_center.jpg', 'face_center', 'AVATAR'),
    (9, 9, 'https://res.cloudinary.com/demo/image/upload/bike.jpg', 'bike', 'POSTER'),
    (10, 10, 'https://res.cloudinary.com/demo/image/upload/couple.jpg', 'couple', 'GALLERY'),
    (11, 11, 'https://res.cloudinary.com/demo/image/upload/park.jpg', 'park', 'GALLERY'),
    (12, 12, 'https://res.cloudinary.com/demo/image/upload/balloons.jpg', 'balloons', 'GALLERY'),
    (13, 13, 'https://res.cloudinary.com/demo/image/upload/street.jpg', 'street', 'POSTER'),
    (14, 14, 'https://res.cloudinary.com/demo/image/upload/group.jpg', 'group', 'GALLERY'),
    (15, 15, 'https://res.cloudinary.com/demo/image/upload/beach.jpg', 'beach', 'GALLERY'),
    (16, 17, 'https://res.cloudinary.com/demo/image/upload/cld-sample.jpg', 'cld-sample', 'GALLERY');

UPDATE users SET avatar_image_id = 7 WHERE user_id = 2;
UPDATE users SET avatar_image_id = 8 WHERE user_id = 3;
UPDATE ticket_types SET sale_start_at = CURRENT_TIMESTAMP + INTERVAL '3 days' WHERE show_id = 18;

INSERT INTO bookings (booking_id, user_id, booking_code, contact_name, contact_email, contact_phone, booking_date, expires_at, status, subtotal, total_amount) VALUES
    (1, 4, 'NATFU-BK-0001', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', CURRENT_TIMESTAMP - INTERVAL '1 days', CURRENT_TIMESTAMP - INTERVAL '1 days' + INTERVAL '15 minutes', 'CONFIRMED', 4400000, 4460000),
    (2, 4, 'NATFU-BK-0002', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', CURRENT_TIMESTAMP - INTERVAL '2 minutes', CURRENT_TIMESTAMP + INTERVAL '13 minutes', 'PENDING', 3500000, 3520000),
    (3, 5, 'NATFU-BK-0003', 'Nguyễn Thị Mai Anh', 'customer5@natfu.test', '0900000005', CURRENT_TIMESTAMP - INTERVAL '30 minutes', CURRENT_TIMESTAMP - INTERVAL '15 minutes', 'CANCELLED', 1200000, 1220000),
    (4, 5, 'NATFU-BK-0004', 'Nguyễn Thị Mai Anh', 'customer5@natfu.test', '0900000005', CURRENT_TIMESTAMP - INTERVAL '20 days', CURRENT_TIMESTAMP - INTERVAL '20 days' + INTERVAL '15 minutes', 'REFUNDED', 650000, 670000),
    (5, 4, 'NATFU-BK-0005', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', CURRENT_TIMESTAMP - INTERVAL '40 days', CURRENT_TIMESTAMP - INTERVAL '40 days' + INTERVAL '15 minutes', 'CONFIRMED', 1380000, 1420000),
    (6, 5, 'NATFU-BK-0006', 'Nguyễn Thị Mai Anh', 'customer5@natfu.test', '0900000005', CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP - INTERVAL '3 days' + INTERVAL '15 minutes', 'CONFIRMED', 1200000, 1220000),
    (7, 4, 'NATFU-BK-0007', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', CURRENT_TIMESTAMP - INTERVAL '2 days', CURRENT_TIMESTAMP - INTERVAL '2 days' + INTERVAL '15 minutes', 'CONFIRMED', 200000, 240000),
    (8, 4, 'NATFU-BK-0008', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', CURRENT_TIMESTAMP - INTERVAL '1 days', CURRENT_TIMESTAMP - INTERVAL '1 days' + INTERVAL '15 minutes', 'CANCELLED', 800000, 820000);
UPDATE bookings SET cancel_reason='HOLD_EXPIRED', cancelled_at=expires_at WHERE booking_id=8;

INSERT INTO booking_details (booking_detail_id, booking_id, ticket_type_id, quantity, unit_price, subtotal) VALUES
    (1, 1, 2, 2, 1800000, 3600000),
    (2, 1, 1, 1, 800000, 800000),
    (3, 2, 3, 1, 3500000, 3500000),
    (4, 3, 5, 1, 1200000, 1200000),
    (5, 4, 9, 1, 650000, 650000),
    (6, 5, 10, 2, 690000, 1380000),
    (7, 6, 5, 1, 1200000, 1200000),
    (8, 7, 6, 2, 100000, 200000),
    (9, 8, 1, 1, 800000, 800000);

INSERT INTO payments (payment_id, booking_id, transaction_code, gateway_transaction_id, payment_method, amount, status, payment_time, gateway_response) VALUES
    (1, 1, 'NATFU-TXN-0001', NULL, 'VNPAY', 4460000, 'FAILED', NULL, '{"demo":true,"vnp_ResponseCode":"24"}'),
    (2, 1, 'NATFU-TXN-0002', 'DEMO-VNPAY-0002', 'VNPAY', 4460000, 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '1 days' + INTERVAL '5 minutes', '{"demo":true,"vnp_ResponseCode":"00"}'),
    (3, 2, 'NATFU-TXN-0003', NULL, 'VNPAY', 3520000, 'PENDING', NULL, NULL),
    (4, 3, 'NATFU-TXN-0004', NULL, 'VNPAY', 1220000, 'FAILED', NULL, '{"demo":true,"vnp_ResponseCode":"24"}'),
    (5, 4, 'NATFU-TXN-0005', 'DEMO-VNPAY-0005', 'VNPAY', 670000, 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '20 days' + INTERVAL '5 minutes', '{"demo":true,"vnp_ResponseCode":"00"}'),
    (6, 5, 'NATFU-TXN-0006', 'DEMO-VNPAY-0006', 'VNPAY', 1420000, 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '40 days' + INTERVAL '5 minutes', '{"demo":true,"vnp_ResponseCode":"00"}'),
    (7, 6, 'NATFU-TXN-0007', 'DEMO-VNPAY-0007', 'VNPAY', 1220000, 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '3 days' + INTERVAL '5 minutes', '{"demo":true,"vnp_ResponseCode":"00"}'),
    (8, 7, 'NATFU-TXN-0008', 'DEMO-VNPAY-0008', 'VNPAY', 240000, 'SUCCESS', CURRENT_TIMESTAMP - INTERVAL '2 days' + INTERVAL '5 minutes', '{"demo":true,"vnp_ResponseCode":"00"}'),
    (9, 8, 'NATFU-TXN-0009', NULL, 'VNPAY', 820000, 'PENDING', NULL, NULL);

INSERT INTO tickets (ticket_id, booking_detail_id, ticket_type_id, show_id, ticket_code, status, holder_name, holder_email, holder_phone, qr_code_url, qr_token_hash, is_checked_in, check_in_time, version) VALUES
    (1, 1, 2, 1, 'NATFU-TICK-0001', 'VALID', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0001', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (2, 1, 2, 1, 'NATFU-TICK-0002', 'VALID', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0002', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (3, 2, 1, 1, 'NATFU-TICK-0003', 'VALID', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0003', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (4, 5, 9, 7, 'NATFU-TICK-0004', 'CANCELLED', 'Nguyễn Thị Mai Anh', 'customer5@natfu.test', '0900000005', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0004', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (5, 6, 10, 8, 'NATFU-TICK-0005', 'USED', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0005', 'UTF8')), 'hex'), TRUE, CURRENT_TIMESTAMP - INTERVAL '30 days' - INTERVAL '30 minutes', 0),
    (6, 6, 10, 8, 'NATFU-TICK-0006', 'EXPIRED', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0006', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (7, 7, 5, 3, 'NATFU-TICK-0007', 'VALID', 'Nguyễn Thị Mai Anh', 'customer5@natfu.test', '0900000005', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0007', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (8, 8, 6, 4, 'NATFU-TICK-0008', 'VALID', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0008', 'UTF8')), 'hex'), FALSE, NULL, 0),
    (9, 8, 6, 4, 'NATFU-TICK-0009', 'VALID', 'Nguyễn Hoàng Phúc', 'customer4@natfu.test', '0900000004', NULL, encode(sha256(convert_to('NATFU-DEMO-QR-0009', 'UTF8')), 'hex'), FALSE, NULL, 0);

INSERT INTO event_payment_infos (payment_info_id, event_id, account_holder_name, account_number, bank_name, bank_branch, tax_code) VALUES
    (1, 1, 'CONG TY NATFU MUSIC', '001234567890', 'Vietcombank', 'Hà Nội', '0012345678'),
    (2, 2, 'CONG TY ACOUSTIC VIET', '009876543210', 'BIDV', 'TP. Hồ Chí Minh', '0098765432'),
    (3, 8, 'CONG TY NATFU MUSIC', '001234567890', 'Vietcombank', 'Hà Nội', '0012345678');

INSERT INTO payouts (payout_id, event_id, payout_code, total_revenue, platform_fee, net_amount, status, bank_transaction_code, notes, created_at, transferred_at) VALUES
    (1, 8, 'NATFU-PAYOUT-0001', 1380000, 69000, 1311000, 'COMPLETED', 'DEMO-BANK-0001', 'Đối soát mẫu sự kiện đã kết thúc.', CURRENT_TIMESTAMP - INTERVAL '29 days', CURRENT_TIMESTAMP - INTERVAL '20 days'),
    (2, 1, 'NATFU-PAYOUT-0002', 4400000, 220000, 4180000, 'PENDING', NULL, 'Bản ghi đối soát dự kiến; chưa chuyển tiền.', CURRENT_TIMESTAMP - INTERVAL '1 days', NULL),
    (3, 2, 'NATFU-PAYOUT-0003', 1200000, 60000, 1140000, 'PROCESSING', NULL, 'Bản ghi mẫu trạng thái đang xử lý.', CURRENT_TIMESTAMP - INTERVAL '1 days', NULL),
    (4, 7, 'NATFU-PAYOUT-0004', 0, 0, 0, 'REJECTED', NULL, 'Sự kiện đã hủy và đơn hàng đã hoàn tiền.', CURRENT_TIMESTAMP - INTERVAL '1 days', NULL);

-- Sự kiện đầy đủ các phần trên trang chi tiết, gồm sơ đồ minh họa từ Cloudinary Demo.
INSERT INTO events (event_id, organizer_id, category_id, title, slug, thumbnail_url, start_date, end_date, status, is_featured) VALUES
    (21, 2, 1, 'Sắc Màu Âm Nhạc 2026', 'sac-mau-am-nhac-2026', 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1200,h_900/e_colorize:100,co_rgb:FAE8E1/l_text:Arial_68_bold:S%E1%BA%AEC%20M%C3%80U%20%C3%82M%20NH%E1%BA%A0C,co_rgb:A93624/fl_layer_apply,g_north,y_180/l_text:Arial_40_bold:MUSIC%20FESTIVAL%202026,co_rgb:414A52/fl_layer_apply,g_north,y_300/l_text:Arial_32_bold:H%C3%80%20N%E1%BB%98I%20-%20H%E1%BB%92%20CH%C3%8D%20MINH,co_rgb:68727C/fl_layer_apply,g_north,y_410/l_text:Arial_36_bold:GA%20-%20VIP%20-%20VVIP,co_rgb:A93624/fl_layer_apply,g_north,y_530/face_top.jpg', CURRENT_TIMESTAMP + INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '16 days 3 hours', 'PUBLISHED', FALSE);

INSERT INTO shows (show_id, event_id, venue_id, show_name, start_time, end_time, status) VALUES
    (23, 21, 2, 'Sắc Màu Âm Nhạc - TP. Hồ Chí Minh', CURRENT_TIMESTAMP + INTERVAL '14 days', CURRENT_TIMESTAMP + INTERVAL '14 days 3 hours', 'SCHEDULED'),
    (24, 21, 1, 'Sắc Màu Âm Nhạc - Hà Nội', CURRENT_TIMESTAMP + INTERVAL '16 days', CURRENT_TIMESTAMP + INTERVAL '16 days 3 hours', 'SCHEDULED');

INSERT INTO ticket_types (ticket_type_id, show_id, name, description, price, total_quantity, sold_quantity, max_per_order, sale_start_at, sale_end_at) VALUES
    (24, 23, 'GA', 'Khu vực đứng phổ thông với không gian thưởng thức âm nhạc rộng rãi.', 300000, 1000, 50, 6, CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '13 days'),
    (25, 23, 'VIP', 'Khu vực gần sân khấu, lối vào dành cho khán giả VIP.', 800000, 300, 300, 4, CURRENT_TIMESTAMP - INTERVAL '7 days', CURRENT_TIMESTAMP + INTERVAL '13 days'),
    (26, 23, 'VVIP', 'Khu vực trung tâm gần sân khấu, ghế ngồi và hướng nhìn ưu tiên.', 1500000, 80, 0, 2, CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP + INTERVAL '13 days'),
    (27, 23, 'Vé mời', 'Vé tham dự miễn phí với số lượng giới hạn tại khu GA.', 0, 20, 0, 1, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '13 days'),
    (28, 24, 'GA Hà Nội', 'Khu vực đứng phổ thông tại đêm diễn Hà Nội.', 350000, 800, 0, 6, CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP + INTERVAL '15 days'),
    (29, 24, 'VIP Hà Nội', 'Khu vực khán giả VIP gần sân khấu tại Hà Nội.', 900000, 200, 0, 4, CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP + INTERVAL '15 days'),
    (30, 24, 'VVIP Hà Nội', 'Hạng vé có ghế ngồi và hướng nhìn trung tâm sân khấu.', 1800000, 50, 0, 2, CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP + INTERVAL '15 days');

INSERT INTO images (image_id, event_id, image_url, image_public_id, type) VALUES
    (17, 21, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1200,h_900/e_colorize:100,co_rgb:F6F4EF/l_text:Arial_40_bold:S%C6%A0%20%C4%90%E1%BB%92%20KHU%20V%E1%BB%B0C,co_rgb:20252B/fl_layer_apply,g_north,y_30/l_text:Arial_46_bold:S%C3%82N%20KH%E1%BA%A4U,co_rgb:FFFFFF/b_rgb:20252B,c_mpad,w_980,h_130/fl_layer_apply,g_north,y_110/l_text:Arial_36_bold:VVIP,co_rgb:FFFFFF/b_rgb:A93624,c_mpad,w_900,h_120/fl_layer_apply,g_north,y_280/l_text:Arial_36_bold:VIP,co_rgb:A93624/b_rgb:F6C7BA,c_mpad,w_1000,h_130/fl_layer_apply,g_north,y_430/l_text:Arial_36_bold:GA,co_rgb:414A52/b_rgb:E2DED5,c_mpad,w_1000,h_140/fl_layer_apply,g_north,y_590/l_text:Arial_28_bold:C%E1%BB%94NG%20V%C3%80O,co_rgb:68727C/fl_layer_apply,g_north,y_800/cloudinary_icon.jpg', 'cloudinary_icon', 'SEAT_MAP'),
    (18, 21, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1200,h_900/e_colorize:100,co_rgb:FAE8E1/l_text:Arial_68_bold:S%E1%BA%AEC%20M%C3%80U%20%C3%82M%20NH%E1%BA%A0C,co_rgb:A93624/fl_layer_apply,g_north,y_180/l_text:Arial_40_bold:MUSIC%20FESTIVAL%202026,co_rgb:414A52/fl_layer_apply,g_north,y_300/l_text:Arial_32_bold:H%C3%80%20N%E1%BB%98I%20-%20H%E1%BB%92%20CH%C3%8D%20MINH,co_rgb:68727C/fl_layer_apply,g_north,y_410/l_text:Arial_36_bold:GA%20-%20VIP%20-%20VVIP,co_rgb:A93624/fl_layer_apply,g_north,y_530/face_top.jpg', 'face_top', 'BANNER'),
    (19, 21, 'https://res.cloudinary.com/demo/image/upload/dancer.jpg', 'dancer', 'GALLERY'),
    (20, 21, 'https://res.cloudinary.com/demo/image/upload/samples/people/jazz.jpg', 'samples/people/jazz', 'POSTER'),
    (21, 21, 'https://res.cloudinary.com/demo/image/upload/samples/food/spices.jpg', 'samples/food/spices', 'GALLERY');

-- Mỗi sự kiện công khai có một ảnh giới thiệu; bản nháp chưa có ảnh để NULL.
INSERT INTO images (image_id, event_id, image_url, image_public_id, type) VALUES
    (22, 1, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:NATFU%20Live%20Concert,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:%C3%82m%20nh%E1%BA%A1c%20v%C3%A0%20c%E1%BA%A3m%20x%C3%BAc.%0AK%E1%BA%BFt%20n%E1%BB%91i%20v%C3%A0%20s%E1%BA%BB%20chia.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/imagecon-group.jpg', 'samples/imagecon-group', 'INTRODUCTION'),
    (23, 2, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:%C4%90%C3%AAm%20nh%E1%BA%A1c%20Acoustic%20Vi%E1%BB%87t,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Giai%20%C4%91i%E1%BB%87u%20m%E1%BB%99c%20m%E1%BA%A1c.%0AKh%C3%B4ng%20gian%20g%E1%BA%A7n%20g%C5%A9i.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/people/kitchen-bar.jpg', 'samples/people/kitchen-bar', 'INTRODUCTION'),
    (24, 3, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Workshop%20Backend%20v%C3%A0%20ORM,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Chia%20s%E1%BA%BB%20ki%E1%BA%BFn%20th%E1%BB%A9c.%0AC%C3%B9ng%20h%E1%BB%8Dc%20h%E1%BB%8Fi%20v%C3%A0%20th%E1%BB%B1c%20h%C3%A0nh.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/cloudinary-group.jpg', 'samples/cloudinary-group', 'INTRODUCTION'),
    (25, 8, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Concert%20%C4%91%C3%A3%20k%E1%BA%BFt%20th%C3%BAc,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:%C3%82m%20nh%E1%BA%A1c%20v%C3%A0%20c%E1%BA%A3m%20x%C3%BAc.%0AK%E1%BA%BFt%20n%E1%BB%91i%20v%C3%A0%20s%E1%BA%BB%20chia.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/landscapes/nature-mountains.jpg', 'samples/landscapes/nature-mountains', 'INTRODUCTION'),
    (26, 9, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Ch%E1%BA%A1y%20b%E1%BB%99%20B%C3%ACnh%20Minh%205K,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Th%E1%BB%83%20thao%20v%C3%A0%20s%E1%BB%A9c%20kh%E1%BB%8Fe.%0AK%E1%BA%BFt%20n%E1%BB%91i%20c%E1%BB%99ng%20%C4%91%E1%BB%93ng.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/people/bicycle.jpg', 'samples/people/bicycle', 'INTRODUCTION'),
    (27, 10, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:K%E1%BB%8Bch%20%C4%90%C3%AAm%20Tr%C4%83ng,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:S%C3%A2n%20kh%E1%BA%A5u%20v%C3%A0%20ngh%E1%BB%87%20thu%E1%BA%ADt.%0AC%C3%B9ng%20tr%E1%BA%A3i%20nghi%E1%BB%87m.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/people/smiling-man.jpg', 'samples/people/smiling-man', 'INTRODUCTION'),
    (28, 11, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:S%E1%BA%AFc%20M%C3%A0u%20%C4%90%C6%B0%C6%A1ng%20%C4%90%E1%BA%A1i,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Kh%C3%A1m%20ph%C3%A1%20ngh%E1%BB%87%20thu%E1%BA%ADt.%0AC%E1%BA%A3m%20nh%E1%BA%ADn%20v%C3%A0%20s%C3%A1ng%20t%E1%BA%A1o.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/landscapes/architecture-signs.jpg', 'samples/landscapes/architecture-signs', 'INTRODUCTION'),
    (29, 12, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:L%E1%BB%85%20h%E1%BB%99i%20H%C6%B0%C6%A1ng%20V%E1%BB%8B%20Vi%E1%BB%87t,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:V%C4%83n%20h%C3%B3a%20v%C3%A0%20%E1%BA%A9m%20th%E1%BB%B1c.%0ATr%E1%BA%A3i%20nghi%E1%BB%87m%20l%E1%BB%85%20h%E1%BB%99i.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/food/dessert.jpg', 'samples/food/dessert', 'INTRODUCTION'),
    (30, 13, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Workshop%20Nhi%E1%BA%BFp%20%E1%BA%A2nh%20%C4%90%C6%B0%E1%BB%9Dng%20Ph%E1%BB%91,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Chia%20s%E1%BA%BB%20ki%E1%BA%BFn%20th%E1%BB%A9c.%0AC%C3%B9ng%20h%E1%BB%8Dc%20h%E1%BB%8Fi%20v%C3%A0%20th%E1%BB%B1c%20h%C3%A0nh.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/docs/camera.jpg', 'docs/camera', 'INTRODUCTION'),
    (31, 14, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Giai%20%C4%90i%E1%BB%87u%20Th%C3%A0nh%20Ph%E1%BB%91,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:%C3%82m%20nh%E1%BA%A1c%20v%C3%A0%20c%E1%BA%A3m%20x%C3%BAc.%0AK%E1%BA%BFt%20n%E1%BB%91i%20v%C3%A0%20s%E1%BA%BB%20chia.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/landscapes/girl-urban-view.jpg', 'samples/landscapes/girl-urban-view', 'INTRODUCTION'),
    (32, 15, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Acoustic%20M%E1%BB%99c%20-%20Giai%20%C4%90i%E1%BB%87u%20Cao%20Nguy%C3%AAn,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Giai%20%C4%91i%E1%BB%87u%20m%E1%BB%99c%20m%E1%BA%A1c.%0AKh%C3%B4ng%20gian%20g%E1%BA%A7n%20g%C5%A9i.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/landscapes/landscape-panorama.jpg', 'samples/landscapes/landscape-panorama', 'INTRODUCTION'),
    (33, 16, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Ng%C3%A0y%20H%E1%BB%99i%20C%E1%BA%A7u%20L%C3%B4ng,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Th%E1%BB%83%20thao%20v%C3%A0%20s%E1%BB%A9c%20kh%E1%BB%8Fe.%0AK%E1%BA%BFt%20n%E1%BB%91i%20c%E1%BB%99ng%20%C4%91%E1%BB%93ng.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/bike.jpg', 'samples/bike', 'INTRODUCTION'),
    (34, 17, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Tri%E1%BB%83n%20L%C3%A3m%20%C3%81nh%20S%C3%A1ng,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:Kh%C3%A1m%20ph%C3%A1%20ngh%E1%BB%87%20thu%E1%BA%ADt.%0AC%E1%BA%A3m%20nh%E1%BA%ADn%20v%C3%A0%20s%C3%A1ng%20t%E1%BA%A1o.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/landscapes/beach-boat.jpg', 'samples/landscapes/beach-boat', 'INTRODUCTION'),
    (35, 18, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Kh%C3%B4ng%20Gian%20%E1%BA%A8m%20Th%E1%BB%B1c%20Mi%E1%BB%81n%20T%C3%A2y,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:V%C4%83n%20h%C3%B3a%20v%C3%A0%20%E1%BA%A9m%20th%E1%BB%B1c.%0ATr%E1%BA%A3i%20nghi%E1%BB%87m%20l%E1%BB%85%20h%E1%BB%99i.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/food/pot-mussels.jpg', 'samples/food/pot-mussels', 'INTRODUCTION'),
    (36, 19, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:Giai%20%C4%90i%E1%BB%87u%20M%C3%B9a%20Thu,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:%C3%82m%20nh%E1%BA%A1c%20v%C3%A0%20c%E1%BA%A3m%20x%C3%BAc.%0AK%E1%BA%BFt%20n%E1%BB%91i%20v%C3%A0%20s%E1%BA%BB%20chia.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/yellow_tulip.jpg', 'yellow_tulip', 'INTRODUCTION'),
    (37, 20, 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:S%C3%A2n%20Kh%E1%BA%A5u%20Cu%E1%BB%91i%20Tu%E1%BA%A7n,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:S%C3%A2n%20kh%E1%BA%A5u%20v%C3%A0%20ngh%E1%BB%87%20thu%E1%BA%ADt.%0AC%C3%B9ng%20tr%E1%BA%A3i%20nghi%E1%BB%87m.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/balloons.jpg', 'samples/balloons', 'INTRODUCTION');

UPDATE events SET description_image_id = 22 WHERE event_id = 1;
UPDATE events SET description_image_id = 23 WHERE event_id = 2;
UPDATE events SET description_image_id = 24 WHERE event_id = 3;
UPDATE events SET description_image_id = 25 WHERE event_id = 8;
UPDATE events SET description_image_id = 26 WHERE event_id = 9;
UPDATE events SET description_image_id = 27 WHERE event_id = 10;
UPDATE events SET description_image_id = 28 WHERE event_id = 11;
UPDATE events SET description_image_id = 29 WHERE event_id = 12;
UPDATE events SET description_image_id = 30 WHERE event_id = 13;
UPDATE events SET description_image_id = 31 WHERE event_id = 14;
UPDATE events SET description_image_id = 32 WHERE event_id = 15;
UPDATE events SET description_image_id = 33 WHERE event_id = 16;
UPDATE events SET description_image_id = 34 WHERE event_id = 17;
UPDATE events SET description_image_id = 35 WHERE event_id = 18;
UPDATE events SET description_image_id = 36 WHERE event_id = 19;
UPDATE events SET description_image_id = 37 WHERE event_id = 20;
UPDATE images SET image_url = 'https://res.cloudinary.com/demo/image/upload/c_fill,w_1000,h_560/c_pad,w_1000,h_1600,g_north,b_rgb:F6F4EF/l_text:Arial_30_bold:NATFU%20TICKET,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_640/l_text:Arial_42_bold:S%E1%BA%AFc%20M%C3%A0u%20%C3%82m%20Nh%E1%BA%A1c%202026,co_rgb:20252B/c_limit,w_880/fl_layer_apply,g_north,y_740/l_text:Arial_34_bold:%C3%82m%20nh%E1%BA%A1c%20v%C3%A0%20c%E1%BA%A3m%20x%C3%BAc.%0AK%E1%BA%BFt%20n%E1%BB%91i%20v%C3%A0%20s%E1%BA%BB%20chia.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_920/l_text:Arial_32_bold:L%E1%BB%8Bch%20di%E1%BB%85n%20v%C3%A0%20c%C3%A1c%20h%E1%BA%A1ng%20v%C3%A9%0AXem%20th%C3%B4ng%20tin%20b%C3%AAn%20d%C6%B0%E1%BB%9Bi.,co_rgb:414A52/c_limit,w_880/fl_layer_apply,g_north,y_1180/l_text:Arial_28_bold:Tr%C3%A2n%20tr%E1%BB%8Dng%20ch%C3%A0o%20%C4%91%C3%B3n%20b%E1%BA%A1n.,co_rgb:A93624/c_limit,w_880/fl_layer_apply,g_north,y_1450/samples/people/jazz.jpg', type = 'INTRODUCTION' WHERE image_id = 20;
UPDATE events SET description_image_id = 20 WHERE event_id = 21;

SELECT setval(pg_get_serial_sequence('accounts', 'account_id'), COALESCE(MAX(account_id), 1), MAX(account_id) IS NOT NULL) FROM accounts;
SELECT setval(pg_get_serial_sequence('users', 'user_id'), COALESCE(MAX(user_id), 1), MAX(user_id) IS NOT NULL) FROM users;
SELECT setval(pg_get_serial_sequence('venues', 'venue_id'), COALESCE(MAX(venue_id), 1), MAX(venue_id) IS NOT NULL) FROM venues;
SELECT setval(pg_get_serial_sequence('events', 'event_id'), COALESCE(MAX(event_id), 1), MAX(event_id) IS NOT NULL) FROM events;
SELECT setval(pg_get_serial_sequence('shows', 'show_id'), COALESCE(MAX(show_id), 1), MAX(show_id) IS NOT NULL) FROM shows;
SELECT setval(pg_get_serial_sequence('images', 'image_id'), COALESCE(MAX(image_id), 1), MAX(image_id) IS NOT NULL) FROM images;
SELECT setval(pg_get_serial_sequence('ticket_types', 'ticket_type_id'), COALESCE(MAX(ticket_type_id), 1), MAX(ticket_type_id) IS NOT NULL) FROM ticket_types;
SELECT setval(pg_get_serial_sequence('bookings', 'booking_id'), COALESCE(MAX(booking_id), 1), MAX(booking_id) IS NOT NULL) FROM bookings;
SELECT setval(pg_get_serial_sequence('booking_details', 'booking_detail_id'), COALESCE(MAX(booking_detail_id), 1), MAX(booking_detail_id) IS NOT NULL) FROM booking_details;
SELECT setval(pg_get_serial_sequence('payments', 'payment_id'), COALESCE(MAX(payment_id), 1), MAX(payment_id) IS NOT NULL) FROM payments;
SELECT setval(pg_get_serial_sequence('tickets', 'ticket_id'), COALESCE(MAX(ticket_id), 1), MAX(ticket_id) IS NOT NULL) FROM tickets;
SELECT setval(pg_get_serial_sequence('event_payment_infos', 'payment_info_id'), COALESCE(MAX(payment_info_id), 1), MAX(payment_info_id) IS NOT NULL) FROM event_payment_infos;
SELECT setval(pg_get_serial_sequence('payouts', 'payout_id'), COALESCE(MAX(payout_id), 1), MAX(payout_id) IS NOT NULL) FROM payouts;

-- Chỉ số và trạng thái dữ liệu mẫu.
UPDATE bookings SET platform_fee_amount=total_amount-subtotal WHERE idempotency_key IS NULL;
UPDATE ticket_types t SET reserved_quantity=COALESCE((SELECT SUM(d.quantity) FROM booking_details d JOIN bookings b USING(booking_id) WHERE d.ticket_type_id=t.ticket_type_id AND b.status='PENDING'),0);

-- These historical events predate the payment reminder job.
UPDATE events SET payment_info_reminder_status = 'SKIPPED' WHERE event_id IN (8, 19);

COMMIT;
