BEGIN;

-- SePay refund is based on the original SePay transaction, not a buyer bank account stored by us.
ALTER TABLE payment_receipts
    DROP COLUMN IF EXISTS payer_sandbox_bank_account_id,
    DROP COLUMN IF EXISTS payer_sandbox_account_number;

-- Remove this table only if it was created from the earlier, superseded Sandbox-account design.
DROP TABLE IF EXISTS user_sandbox_bank_accounts;

COMMIT;
