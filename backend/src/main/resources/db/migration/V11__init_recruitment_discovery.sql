CREATE TABLE discovery_sources (
    code VARCHAR(40) PRIMARY KEY,
    next_run_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    lease_until TIMESTAMPTZ,
    claim_token UUID,
    last_success_at TIMESTAMPTZ,
    last_failure_at TIMESTAMPTZ,
    failure_code VARCHAR(48),
    consecutive_failures INTEGER NOT NULL DEFAULT 0 CHECK (consecutive_failures >= 0),
    etag VARCHAR(512),
    last_modified VARCHAR(128),
    last_full_fetch_at TIMESTAMPTZ,
    CHECK ((lease_until IS NULL) = (claim_token IS NULL))
);

CREATE TABLE discovery_runs (
    id UUID PRIMARY KEY,
    source_code VARCHAR(40) NOT NULL REFERENCES discovery_sources(code),
    state VARCHAR(20) NOT NULL CHECK (state IN ('RUNNING', 'SUCCEEDED', 'UNCHANGED', 'FAILED')),
    started_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    completed_at TIMESTAMPTZ,
    found_count INTEGER NOT NULL DEFAULT 0,
    staged_count INTEGER NOT NULL DEFAULT 0,
    error_code VARCHAR(48)
);

CREATE INDEX idx_discovery_runs_recent ON discovery_runs(started_at DESC, id DESC);
CREATE INDEX idx_discovery_running ON discovery_runs(source_code) WHERE state = 'RUNNING';

CREATE TABLE discovery_notices (
    id UUID PRIMARY KEY,
    source_code VARCHAR(40) NOT NULL REFERENCES discovery_sources(code),
    canonical_url VARCHAR(2048) NOT NULL,
    official_identifier VARCHAR(100),
    title VARCHAR(250) NOT NULL,
    notice_date DATE,
    kind VARCHAR(12) NOT NULL CHECK (kind IN ('NOTICE', 'AMENDMENT')),
    sha256 VARCHAR(64) NOT NULL,
    size_bytes INTEGER NOT NULL CHECK (size_bytes > 0),
    pdf BYTEA,
    state VARCHAR(24) NOT NULL DEFAULT 'QUEUED'
        CHECK (state IN ('QUEUED', 'PROCESSING', 'NEEDS_REVIEW', 'FAILED', 'IMPORTED', 'DISMISSED')),
    claim_token UUID,
    lease_until TIMESTAMPTZ,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts BETWEEN 0 AND 3),
    available_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    page_count INTEGER,
    readable_pages INTEGER,
    error_code VARCHAR(48),
    recruitment_id UUID REFERENCES recruitments(id) ON DELETE SET NULL,
    document_id UUID REFERENCES documents(id) ON DELETE SET NULL,
    extraction_run_id UUID REFERENCES extraction_runs(id) ON DELETE SET NULL,
    extraction_state VARCHAR(24) CHECK (extraction_state IN
        ('WAITING_FOR_TEXT', 'WAITING_FOR_PROVIDER', 'QUEUED', 'MANUAL_REVIEW')),
    extraction_next_at TIMESTAMPTZ,
    handled_by UUID REFERENCES users(id) ON DELETE SET NULL,
    discovered_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (source_code, sha256),
    CHECK ((state = 'PROCESSING') = (claim_token IS NOT NULL AND lease_until IS NOT NULL)),
    CHECK ((state IN ('IMPORTED','DISMISSED')) = (pdf IS NULL))
);

CREATE INDEX idx_discovery_notices_recent ON discovery_notices(discovered_at DESC, id DESC);
CREATE INDEX idx_discovery_notice_work ON discovery_notices(available_at, id) WHERE state = 'QUEUED';
CREATE INDEX idx_discovery_notice_leases ON discovery_notices(lease_until) WHERE state = 'PROCESSING';
CREATE INDEX idx_discovery_notice_identity ON discovery_notices(source_code, official_identifier);
CREATE INDEX idx_discovery_notice_url ON discovery_notices(source_code, canonical_url);
CREATE INDEX idx_discovery_extraction_work ON discovery_notices(extraction_next_at)
    WHERE state = 'IMPORTED' AND extraction_next_at IS NOT NULL;

INSERT INTO discovery_sources(code) VALUES ('RRB_CHANDIGARH');
