# Data Model — SarkariFit AI

Schema governance is owned by **Flyway** (`backend/src/main/resources/db/migration/`). Hibernate operates strictly in `ddl-auto=validate` mode.

## Applied Migrations

### `V1__init_extensions_and_system_metadata.sql`

- **Extensions enabled:** `vector` (`pgvector`), `pgcrypto`.
- **Table:** `system_metadata` (`id`, `meta_key`, `meta_value`, `updated_at`).

### `V2__init_auth_and_users.sql`

- **`users`:**
  - `id` (`UUID` PK), `email` (`VARCHAR(255)`), `email_normalized` (`VARCHAR(255)`, unique `uk_users_email_normalized`), `password_hash` (`VARCHAR(255)`), `full_name` (`VARCHAR(150)`), `role` (`VARCHAR(30)`, `USER` | `ADMIN`), `email_verified` (`BOOLEAN`), `enabled` (`BOOLEAN`), `token_version` (`BIGINT`), `version` (`BIGINT` optimistic lock), `created_at` (`TIMESTAMPTZ`), `updated_at` (`TIMESTAMPTZ`).
- **`refresh_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `family_id` (`UUID`), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique `uk_refresh_tokens_token_hash`), `expires_at` (`TIMESTAMPTZ`), `revoked_at` (`TIMESTAMPTZ` nullable), `replaced_by_token_id` (`UUID` self-FK nullable), `created_at` (`TIMESTAMPTZ`).
  - Indexes on `user_id`, `family_id`, `expires_at`.
- **`email_verification_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique), `expires_at` (`TIMESTAMPTZ`), `used_at` (`TIMESTAMPTZ` nullable), `created_at` (`TIMESTAMPTZ`).
- **`password_reset_tokens`:**
  - `id` (`UUID` PK), `user_id` (`UUID` FK -> `users.id` ON DELETE CASCADE), `token_hash` (`VARCHAR(64)` SHA-256 hex, unique), `expires_at` (`TIMESTAMPTZ`), `used_at` (`TIMESTAMPTZ` nullable), `created_at` (`TIMESTAMPTZ`).

### `V3__init_candidate_profiles_and_preferences.sql`

- `candidate_profiles` holds identifying eligibility facts, domicile, optional physical measurements, and the matching-input version. Each account has at most one row.
- `candidate_qualifications` and `candidate_experiences` hold multiple academic and work records per account. Both index `user_id`.
- `job_preferences` and `notification_preferences` have one row per account. Job preference collections use the `job_preference_organizations`, `job_preference_categories`, and `job_preference_locations` tables.
- Candidate tables use UUID keys, cascading foreign keys, timestamps, and optimistic entity versions. The profile's `profile_version` starts at 1 and advances transactionally on writes to matching inputs. Existing accounts get singleton defaults on first use.
