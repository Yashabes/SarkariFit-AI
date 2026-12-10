CREATE TABLE job_matches (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    profile_version BIGINT,
    rule_version VARCHAR(64) NOT NULL,
    matched_on DATE NOT NULL,
    decision JSONB NOT NULL CHECK (jsonb_typeof(decision) = 'object'),
    PRIMARY KEY (user_id, post_id)
);

CREATE INDEX idx_job_matches_post ON job_matches(post_id);
CREATE INDEX idx_job_posts_recommendation_deadline ON job_posts(closes_on, id);
