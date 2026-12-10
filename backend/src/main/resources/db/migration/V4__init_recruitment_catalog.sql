CREATE TABLE organizations (
    id UUID PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    website_url VARCHAR(2048) NOT NULL
);

CREATE TABLE recruitment_sources (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    name VARCHAR(200) NOT NULL,
    source_url VARCHAR(2048) NOT NULL,
    UNIQUE (organization_id, source_url),
    UNIQUE (organization_id, id)
);

CREATE TABLE recruitments (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id),
    source_id UUID,
    notice_number VARCHAR(100) NOT NULL,
    title VARCHAR(250) NOT NULL,
    official_notice_url VARCHAR(2048) NOT NULL,
    notice_date DATE,
    published_at TIMESTAMPTZ,
    FOREIGN KEY (organization_id, source_id) REFERENCES recruitment_sources(organization_id, id)
);

CREATE UNIQUE INDEX uk_recruitments_notice_number ON recruitments (organization_id, lower(notice_number));
CREATE INDEX idx_recruitments_source ON recruitments (organization_id, source_id);

CREATE TABLE job_posts (
    id UUID PRIMARY KEY,
    recruitment_id UUID NOT NULL REFERENCES recruitments(id) ON DELETE CASCADE,
    code VARCHAR(40) NOT NULL,
    title VARCHAR(250) NOT NULL,
    category VARCHAR(100) NOT NULL,
    location VARCHAR(120),
    vacancy_count INTEGER CHECK (vacancy_count >= 0),
    official_application_url VARCHAR(2048),
    opens_on DATE,
    closes_on DATE,
    UNIQUE (recruitment_id, code),
    CHECK (opens_on IS NULL OR closes_on IS NULL OR opens_on <= closes_on)
);

CREATE INDEX idx_job_posts_category ON job_posts (lower(category));
CREATE INDEX idx_job_posts_location ON job_posts (lower(location));

CREATE TABLE eligibility_rules (
    post_id UUID PRIMARY KEY REFERENCES job_posts(id) ON DELETE CASCADE,
    minimum_age INTEGER CHECK (minimum_age BETWEEN 0 AND 100),
    maximum_age INTEGER CHECK (maximum_age BETWEEN 0 AND 100),
    age_cutoff_date DATE,
    qualification_level VARCHAR(30),
    qualification_details VARCHAR(1500),
    minimum_experience_months INTEGER CHECK (minimum_experience_months >= 0),
    nationality VARCHAR(80),
    domicile VARCHAR(100),
    additional_requirements VARCHAR(3000),
    official_reference VARCHAR(300),
    CHECK (minimum_age IS NULL OR maximum_age IS NULL OR minimum_age <= maximum_age),
    CHECK ((minimum_age IS NULL AND maximum_age IS NULL) OR age_cutoff_date IS NOT NULL)
);
