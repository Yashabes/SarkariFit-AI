CREATE TABLE recruitment_amendments (
    notice_id UUID PRIMARY KEY REFERENCES discovery_notices(id),
    recruitment_id UUID NOT NULL REFERENCES recruitments(id),
    version_no INTEGER NOT NULL CHECK (version_no >= 2),
    prior_document UUID REFERENCES documents(id),
    revised_document UUID NOT NULL REFERENCES documents(id),
    before_catalog JSONB NOT NULL,
    after_catalog JSONB,
    link_reason VARCHAR(1000) NOT NULL,
    linked_by UUID NOT NULL REFERENCES users(id),
    linked_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    activated_by UUID REFERENCES users(id),
    activated_at TIMESTAMPTZ,
    activation_reason VARCHAR(1000),
    cancelled BOOLEAN NOT NULL DEFAULT false,
    UNIQUE(recruitment_id, version_no)
);
CREATE UNIQUE INDEX one_pending_amendment ON recruitment_amendments(recruitment_id) WHERE activated_at IS NULL;

CREATE TABLE amendment_evaluations (
    amendment_id UUID NOT NULL REFERENCES recruitment_amendments(notice_id),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    PRIMARY KEY(amendment_id,user_id,post_id)
);

CREATE TABLE amendment_indexes (
    amendment_id UUID NOT NULL REFERENCES recruitment_amendments(notice_id),
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    available_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY(amendment_id,post_id)
);
