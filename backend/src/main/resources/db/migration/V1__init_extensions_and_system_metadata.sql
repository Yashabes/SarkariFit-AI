-- Baseline PostgreSQL extensions required by SarkariFit AI
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Baseline system metadata table to validate Flyway + JPA schema governance
CREATE TABLE system_metadata (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    meta_key VARCHAR(100) NOT NULL,
    meta_value VARCHAR(500) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_system_metadata_key UNIQUE (meta_key)
);

INSERT INTO system_metadata (meta_key, meta_value)
VALUES
    ('schema.baseline.version', '0.1.0'),
    ('platform.affiliation', 'independent-non-government-advisory');
