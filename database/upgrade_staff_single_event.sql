-- Existing databases only. Resolve ambiguous assignments with the organizer
-- before retrying. No account or assignment is deleted by this upgrade.
BEGIN;
LOCK TABLE staff_assignments IN SHARE ROW EXCLUSIVE MODE;
DO $$
BEGIN
    IF EXISTS (SELECT account_id FROM staff_assignments GROUP BY account_id HAVING COUNT(*) > 1) THEN
        RAISE EXCEPTION 'Multiple events assigned to one staff account. Review staff_assignments before retrying.';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'staff_assignments'::regclass
                   AND conname = 'uq_staff_assignments_account') THEN
        ALTER TABLE staff_assignments ADD CONSTRAINT uq_staff_assignments_account UNIQUE (account_id);
    END IF;
END $$;
COMMIT;
