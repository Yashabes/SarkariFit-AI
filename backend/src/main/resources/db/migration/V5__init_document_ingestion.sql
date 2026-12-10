CREATE TABLE documents (
    id UUID PRIMARY KEY,
    uploader_id UUID NOT NULL REFERENCES users(id),
    scope VARCHAR(12) NOT NULL CHECK (scope IN ('PRIVATE', 'OFFICIAL')),
    recruitment_id UUID REFERENCES recruitments(id),
    official_url VARCHAR(2048),
    publication_date DATE,
    file_name VARCHAR(180) NOT NULL,
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    sha256 VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((scope = 'PRIVATE' AND recruitment_id IS NULL AND official_url IS NULL AND publication_date IS NULL)
           OR (scope = 'OFFICIAL' AND recruitment_id IS NOT NULL AND official_url IS NOT NULL))
);

CREATE INDEX idx_documents_uploader ON documents(uploader_id);
CREATE UNIQUE INDEX uk_documents_private_checksum ON documents(uploader_id, sha256) WHERE scope = 'PRIVATE';
CREATE UNIQUE INDEX uk_documents_official_checksum ON documents(recruitment_id, sha256) WHERE scope = 'OFFICIAL';

CREATE TABLE document_pages (
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    extracted_text TEXT NOT NULL,
    ocr_required BOOLEAN NOT NULL,
    PRIMARY KEY (document_id, page_number)
);

CREATE TABLE ingestion_jobs (
    document_id UUID PRIMARY KEY REFERENCES documents(id) ON DELETE CASCADE,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (state IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'NEEDS_REVIEW')),
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    lease_until TIMESTAMPTZ,
    claim_token UUID,
    page_count INTEGER CHECK (page_count > 0),
    error_code VARCHAR(40),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK ((state = 'PROCESSING') = (claim_token IS NOT NULL AND lease_until IS NOT NULL))
);

CREATE INDEX idx_ingestion_pending ON ingestion_jobs(available_at, document_id) WHERE state = 'PENDING';
CREATE INDEX idx_ingestion_leases ON ingestion_jobs(lease_until) WHERE state = 'PROCESSING';

CREATE TABLE document_upload_rates (
    uploader_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    minute_bucket BIGINT NOT NULL,
    uploads INTEGER NOT NULL CHECK (uploads > 0)
);
