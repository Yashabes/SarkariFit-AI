CREATE TABLE extraction_runs (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    requested_by UUID NOT NULL REFERENCES users(id),
    provider VARCHAR(40) NOT NULL,
    model VARCHAR(150) NOT NULL,
    state VARCHAR(16) NOT NULL CHECK (state IN ('PENDING', 'PROCESSING', 'NEEDS_REVIEW', 'FAILED', 'APPROVED', 'REJECTED')),
    raw_response TEXT CHECK (char_length(raw_response) <= 64000),
    proposed_facts JSONB,
    reviewed_facts JSONB,
    review_snapshot JSONB,
    catalog_fingerprint VARCHAR(64),
    reviewed_by UUID REFERENCES users(id),
    reviewed_at TIMESTAMPTZ,
    review_reason VARCHAR(1000),
    error_code VARCHAR(48),
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    started_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    CHECK (state <> 'APPROVED' OR
        (reviewed_facts IS NOT NULL AND review_snapshot IS NOT NULL AND catalog_fingerprint IS NOT NULL)),
    CHECK (state NOT IN ('APPROVED', 'REJECTED') OR
        (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND review_reason IS NOT NULL))
);

CREATE INDEX idx_extraction_runs_document ON extraction_runs(document_id, created_at DESC, id DESC);
CREATE INDEX idx_extraction_runs_pending ON extraction_runs(created_at, id) WHERE state = 'PENDING';
CREATE INDEX idx_extraction_runs_processing ON extraction_runs(started_at) WHERE state = 'PROCESSING';
CREATE UNIQUE INDEX uk_extraction_runs_active ON extraction_runs(document_id)
    WHERE state IN ('PENDING', 'PROCESSING');
CREATE INDEX idx_official_documents_recruitment ON documents(recruitment_id, created_at DESC, id DESC)
    WHERE scope = 'OFFICIAL';
