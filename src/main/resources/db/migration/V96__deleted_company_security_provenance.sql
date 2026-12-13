ALTER TABLE security_event ADD COLUMN IF NOT EXISTS deleted_company_id BIGINT;
ALTER TABLE security_event ADD COLUMN IF NOT EXISTS deleted_company_code VARCHAR(64);
