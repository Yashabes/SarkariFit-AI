INSERT INTO discovery_sources(code) VALUES ('RRB_REGIONAL');
ALTER TABLE discovery_notices DROP CONSTRAINT discovery_notices_kind_check;
ALTER TABLE discovery_notices ADD CHECK (kind IN ('NOTICE','AMENDMENT','CORRIGENDUM','CANCELLATION')),
    ADD COLUMN remarks VARCHAR(1000),
    ADD COLUMN summary_id UUID REFERENCES document_summaries(id) ON DELETE SET NULL,
    ADD COLUMN summary_error VARCHAR(48),
    ADD COLUMN summary_next_at TIMESTAMPTZ;
