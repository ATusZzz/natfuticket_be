CREATE TABLE IF NOT EXISTS staff_assignments (
  assignment_id BIGSERIAL PRIMARY KEY,
  event_id BIGINT NOT NULL REFERENCES events(event_id),
  account_id BIGINT NOT NULL REFERENCES accounts(account_id),
  UNIQUE (event_id, account_id)
);
