ALTER TABLE notification_preferences ADD COLUMN conditional_matches_enabled BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE notification_outbox (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    edition TEXT NOT NULL,
    profile_version BIGINT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('MATCH','AMENDMENT','CANCELLATION')),
    prior_match BOOLEAN NOT NULL,
    state TEXT NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','DONE','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    available_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(user_id,post_id,edition,profile_version)
);
CREATE INDEX notification_outbox_due ON notification_outbox(available_at,id) WHERE state='PENDING';

CREATE TABLE notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    edition TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('MATCH','CONDITIONAL_MATCH','AMENDMENT','CANCELLATION')),
    title VARCHAR(250) NOT NULL,
    official_url VARCHAR(2048) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    read_at TIMESTAMPTZ,
    UNIQUE(user_id,post_id,edition)
);
CREATE INDEX notification_inbox ON notifications(user_id,created_at DESC,id DESC);
CREATE INDEX notification_unread ON notifications(user_id) WHERE read_at IS NULL;
