ALTER TABLE candidate_qualifications
    ADD COLUMN final_year BOOLEAN,
    ADD CONSTRAINT chk_candidate_qualifications_final_year
        CHECK (final_year IS NULL OR status = 'PURSUING');

CREATE TABLE post_eligibility_policies (
    post_id UUID PRIMARY KEY REFERENCES job_posts(id) ON DELETE CASCADE,
    source_document_id UUID REFERENCES documents(id),
    policy JSONB NOT NULL CHECK (jsonb_typeof(policy) = 'object'),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE eligibility_results (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    profile_version BIGINT,
    rule_version VARCHAR(64) NOT NULL,
    evaluated_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(24) NOT NULL
        CHECK (status IN ('ELIGIBLE', 'CONDITIONALLY_ELIGIBLE', 'NOT_ELIGIBLE', 'NEEDS_VERIFICATION')),
    rule_results JSONB NOT NULL CHECK (jsonb_typeof(rule_results) = 'object'),
    PRIMARY KEY (user_id, post_id)
);

CREATE INDEX idx_eligibility_results_post ON eligibility_results(post_id);
