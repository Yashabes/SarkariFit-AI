ALTER TABLE notification_outbox DROP CONSTRAINT notification_outbox_kind_check;
ALTER TABLE notification_outbox ADD CHECK(kind IN ('MATCH','AMENDMENT','CANCELLATION','DEADLINE_7','DEADLINE_3','DEADLINE_1'));
ALTER TABLE notifications DROP CONSTRAINT notifications_kind_check;
ALTER TABLE notifications ADD CHECK(kind IN ('MATCH','CONDITIONAL_MATCH','AMENDMENT','CANCELLATION','DEADLINE_7','DEADLINE_3','DEADLINE_1'));

ALTER TABLE notification_preferences ADD COLUMN subscription_id UUID NOT NULL DEFAULT gen_random_uuid() UNIQUE;
CREATE FUNCTION rotate_alert_subscription() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.email_alerts_enabled IS DISTINCT FROM OLD.email_alerts_enabled THEN
        NEW.subscription_id := gen_random_uuid();
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER rotate_alert_subscription BEFORE UPDATE ON notification_preferences
    FOR EACH ROW EXECUTE FUNCTION rotate_alert_subscription();

CREATE TABLE email_alert_outbox (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES job_posts(id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL,
    edition TEXT NOT NULL,
    kind TEXT NOT NULL CHECK(kind IN ('MATCH','AMENDMENT','CANCELLATION','DEADLINE_7','DEADLINE_3','DEADLINE_1')),
    prior_match BOOLEAN NOT NULL,
    profile_version BIGINT NOT NULL,
    state TEXT NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','SENT','SKIPPED','FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    available_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(user_id,post_id,edition,profile_version,subscription_id)
);
CREATE INDEX email_alert_due ON email_alert_outbox(available_at,user_id,id) WHERE state='PENDING';
CREATE UNIQUE INDEX email_alert_delivered ON email_alert_outbox(user_id,post_id,edition) WHERE state='SENT';
CREATE TABLE email_delivery_attempts (
    alert_id BIGINT NOT NULL REFERENCES email_alert_outbox(id) ON DELETE CASCADE,
    attempt INTEGER NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    outcome TEXT NOT NULL CHECK(outcome IN ('ACCEPTED','SMTP_ERROR')),
    PRIMARY KEY(alert_id,attempt)
);

CREATE INDEX email_alert_recipient_due ON email_alert_outbox(user_id,available_at,id) WHERE state='PENDING';

CREATE FUNCTION refresh_pending_email_alerts() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.subscription_id <> NEW.subscription_id THEN
        UPDATE email_alert_outbox SET state='SKIPPED'
        WHERE user_id=NEW.user_id AND subscription_id=OLD.subscription_id AND state='PENDING';
    ELSIF OLD.alert_frequency <> NEW.alert_frequency THEN
        UPDATE email_alert_outbox SET available_at=clock_timestamp()
        WHERE user_id=NEW.user_id AND state='PENDING' AND attempts=0;
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER refresh_pending_email_alerts AFTER UPDATE ON notification_preferences
    FOR EACH ROW EXECUTE FUNCTION refresh_pending_email_alerts();
