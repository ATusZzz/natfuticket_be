-- Chạy trên schema hiện có; không reset dữ liệu.
BEGIN;
LOCK TABLE bookings, booking_details, ticket_types IN SHARE ROW EXCLUSIVE MODE;
ALTER TABLE ticket_types DROP COLUMN IF EXISTS version;
ALTER TABLE ticket_types ADD COLUMN IF NOT EXISTS reserved_quantity INTEGER NOT NULL DEFAULT 0;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS request_hash VARCHAR(64);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS cancel_reason VARCHAR(30);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS platform_fee_percent NUMERIC(5,2) NOT NULL DEFAULT 0;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS platform_fee_amount NUMERIC(19,2) NOT NULL DEFAULT 0;
ALTER TABLE bookings ALTER COLUMN platform_fee_percent DROP NOT NULL;
UPDATE bookings SET platform_fee_percent=NULL WHERE idempotency_key IS NULL;
UPDATE bookings SET platform_fee_amount=total_amount-subtotal WHERE idempotency_key IS NULL;
UPDATE bookings SET status='CANCELLED',cancel_reason='HOLD_EXPIRED',cancelled_at=CURRENT_TIMESTAMP
WHERE status='PENDING' AND expires_at<=CURRENT_TIMESTAMP;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM bookings WHERE status='PENDING' GROUP BY user_id HAVING count(*)>1) THEN
        RAISE EXCEPTION 'Có khách hàng đang có nhiều đơn PENDING còn hạn; cần rà soát trước khi chuyển đổi.';
    END IF;
END $$;
UPDATE ticket_types t SET reserved_quantity=COALESCE((
    SELECT SUM(d.quantity) FROM booking_details d JOIN bookings b USING(booking_id)
    WHERE d.ticket_type_id=t.ticket_type_id AND b.status='PENDING'
),0);
ALTER TABLE ticket_types DROP CONSTRAINT IF EXISTS ck_ticket_reservations;
ALTER TABLE ticket_types ADD CONSTRAINT ck_ticket_reservations
    CHECK (reserved_quantity>=0 AND sold_quantity+reserved_quantity<=total_quantity);
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS ck_booking_cancel_reason;
ALTER TABLE bookings ADD CONSTRAINT ck_booking_cancel_reason
    CHECK (cancel_reason IS NULL OR cancel_reason IN ('USER_CANCELLED','HOLD_EXPIRED','EVENT_CANCELLED'));
CREATE UNIQUE INDEX IF NOT EXISTS ux_booking_one_pending ON bookings(user_id) WHERE status='PENDING';
CREATE UNIQUE INDEX IF NOT EXISTS ux_booking_request ON bookings(user_id,idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_booking_expiration ON bookings(expires_at,booking_id) WHERE status='PENDING';
CREATE INDEX IF NOT EXISTS ix_booking_owner_date ON bookings(user_id,booking_date DESC,booking_id DESC);
CREATE UNIQUE INDEX IF NOT EXISTS ux_booking_ticket_type ON booking_details(booking_id,ticket_type_id);
COMMIT;
