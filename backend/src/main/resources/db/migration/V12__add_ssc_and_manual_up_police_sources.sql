ALTER TABLE discovery_notices ADD COLUMN submitted_by UUID REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE discovery_runs ADD COLUMN downloaded_count INTEGER NOT NULL DEFAULT 0 CHECK (downloaded_count >= 0);

INSERT INTO discovery_sources(code) VALUES ('SSC'), ('UP_POLICE');
