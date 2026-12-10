CREATE TABLE rag_indexes (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    review_id UUID REFERENCES extraction_runs(id) ON DELETE CASCADE,
    post_id UUID REFERENCES job_posts(id) ON DELETE CASCADE,
    index_key VARCHAR(120) NOT NULL,
    CHECK ((review_id IS NULL) = (post_id IS NULL)),
    UNIQUE NULLS NOT DISTINCT (document_id, review_id, post_id, index_key)
);

CREATE TABLE rag_chunks (
    index_id UUID NOT NULL REFERENCES rag_indexes(id) ON DELETE CASCADE,
    ordinal INTEGER NOT NULL,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    section VARCHAR(250) NOT NULL,
    excerpt TEXT NOT NULL,
    embedding vector(1536) NOT NULL,
    PRIMARY KEY (index_id, ordinal)
);

CREATE TABLE chat_sessions (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    document_id UUID REFERENCES documents(id) ON DELETE CASCADE,
    post_id UUID REFERENCES job_posts(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    turns INTEGER NOT NULL DEFAULT 0 CHECK (turns BETWEEN 0 AND 30),
    CHECK ((document_id IS NULL) <> (post_id IS NULL))
);

CREATE INDEX idx_chat_sessions_owner ON chat_sessions(owner_id, created_at DESC, id DESC);

CREATE TABLE chat_messages (
    session_id UUID NOT NULL REFERENCES chat_sessions(id) ON DELETE CASCADE,
    turn INTEGER NOT NULL CHECK (turn BETWEEN 1 AND 30),
    evidence_version TEXT,
    question TEXT NOT NULL,
    response JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (session_id, turn)
);

CREATE TABLE chat_rates (
    owner_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    minute_bucket BIGINT NOT NULL,
    requests INTEGER NOT NULL CHECK (requests > 0)
);
