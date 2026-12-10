-- Candidate profiles, qualifications, experiences, job preferences, and notification preferences (v0.3.0)

CREATE TABLE candidate_profiles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    date_of_birth DATE NULL,
    gender VARCHAR(30) NULL,
    category VARCHAR(30) NULL,
    nationality VARCHAR(80) NULL,
    domicile_state VARCHAR(100) NULL,
    pwd BOOLEAN NOT NULL DEFAULT FALSE,
    pwd_benchmark_percentage INTEGER NULL,
    ex_serviceman BOOLEAN NOT NULL DEFAULT FALSE,
    height_cm NUMERIC(5, 2) NULL,
    weight_kg NUMERIC(5, 2) NULL,
    chest_unexpanded_cm NUMERIC(5, 2) NULL,
    chest_expanded_cm NUMERIC(5, 2) NULL,
    profile_version BIGINT NOT NULL DEFAULT 1,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_candidate_profiles_user_id UNIQUE (user_id),
    CONSTRAINT chk_candidate_profiles_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER', 'PREFER_NOT_TO_SAY')),
    CONSTRAINT chk_candidate_profiles_category CHECK (category IS NULL OR category IN ('GENERAL', 'OBC_NCL', 'SC', 'ST', 'EWS')),
    CONSTRAINT chk_candidate_profiles_pwd_pct CHECK (pwd_benchmark_percentage IS NULL OR (pwd_benchmark_percentage >= 0 AND pwd_benchmark_percentage <= 100)),
    CONSTRAINT chk_candidate_profiles_height CHECK (height_cm IS NULL OR (height_cm > 0 AND height_cm <= 300)),
    CONSTRAINT chk_candidate_profiles_weight CHECK (weight_kg IS NULL OR (weight_kg > 0 AND weight_kg <= 500)),
    CONSTRAINT chk_candidate_profiles_chest_unexp CHECK (chest_unexpanded_cm IS NULL OR (chest_unexpanded_cm > 0 AND chest_unexpanded_cm <= 250)),
    CONSTRAINT chk_candidate_profiles_chest_exp CHECK (chest_expanded_cm IS NULL OR (chest_expanded_cm > 0 AND chest_expanded_cm <= 250))
);

CREATE TABLE candidate_qualifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    level VARCHAR(30) NOT NULL,
    degree_name VARCHAR(150) NOT NULL,
    branch_or_stream VARCHAR(150) NULL,
    board_or_university VARCHAR(200) NULL,
    status VARCHAR(20) NOT NULL,
    completion_date DATE NULL,
    expected_completion_date DATE NULL,
    percentage_marks NUMERIC(5, 2) NULL,
    cgpa NUMERIC(4, 2) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_candidate_qualifications_level CHECK (level IN ('TENTH', 'TWELFTH', 'DIPLOMA', 'UG', 'PG', 'DOCTORATE', 'OTHER')),
    CONSTRAINT chk_candidate_qualifications_status CHECK (status IN ('COMPLETED', 'PURSUING')),
    CONSTRAINT chk_candidate_qualifications_pct CHECK (percentage_marks IS NULL OR (percentage_marks >= 0 AND percentage_marks <= 100)),
    CONSTRAINT chk_candidate_qualifications_cgpa CHECK (cgpa IS NULL OR (cgpa >= 0 AND cgpa <= 10))
);

CREATE INDEX idx_candidate_qualifications_user_id ON candidate_qualifications(user_id);

CREATE TABLE candidate_experiences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    organization_name VARCHAR(200) NOT NULL,
    role_title VARCHAR(150) NOT NULL,
    employment_sector VARCHAR(30) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NULL,
    currently_working BOOLEAN NOT NULL DEFAULT FALSE,
    description VARCHAR(1000) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_candidate_experiences_sector CHECK (employment_sector IN ('GOVERNMENT', 'PSU', 'PRIVATE', 'APPRENTICESHIP', 'INTERNSHIP', 'OTHER'))
);

CREATE INDEX idx_candidate_experiences_user_id ON candidate_experiences(user_id);

CREATE TABLE job_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    technical_focus VARCHAR(30) NOT NULL DEFAULT 'ANY',
    preferred_language VARCHAR(10) NOT NULL DEFAULT 'EN',
    willing_to_relocate BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_job_preferences_user_id UNIQUE (user_id),
    CONSTRAINT chk_job_preferences_focus CHECK (technical_focus IN ('TECHNICAL', 'NON_TECHNICAL', 'ANY')),
    CONSTRAINT chk_job_preferences_lang CHECK (preferred_language IN ('EN', 'HI'))
);

CREATE TABLE job_preference_organizations (
    job_preference_id UUID NOT NULL REFERENCES job_preferences(id) ON DELETE CASCADE,
    organization_code VARCHAR(80) NOT NULL,
    PRIMARY KEY (job_preference_id, organization_code)
);

CREATE TABLE job_preference_categories (
    job_preference_id UUID NOT NULL REFERENCES job_preferences(id) ON DELETE CASCADE,
    category_name VARCHAR(80) NOT NULL,
    PRIMARY KEY (job_preference_id, category_name)
);

CREATE TABLE job_preference_locations (
    job_preference_id UUID NOT NULL REFERENCES job_preferences(id) ON DELETE CASCADE,
    location_name VARCHAR(100) NOT NULL,
    PRIMARY KEY (job_preference_id, location_name)
);

CREATE TABLE notification_preferences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    email_alerts_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    deadline_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    amendment_alerts_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    alert_frequency VARCHAR(30) NOT NULL DEFAULT 'IMMEDIATE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_notification_preferences_user_id UNIQUE (user_id),
    CONSTRAINT chk_notification_preferences_freq CHECK (alert_frequency IN ('IMMEDIATE', 'DAILY_DIGEST', 'WEEKLY_DIGEST'))
);
