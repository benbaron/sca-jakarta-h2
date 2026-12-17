ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS deleted_company_id BIGINT;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS deleted_company_code VARCHAR(64);
