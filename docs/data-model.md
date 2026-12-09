# Data Model — SarkariFit AI

Schema governance is owned by **Flyway** (`backend/src/main/resources/db/migration/`). Hibernate operates strictly in `ddl-auto=validate` mode.

## Applied Migrations

### `V1__init_extensions_and_system_metadata.sql`

- **Extensions enabled:**
  - `vector` (`pgvector`) — vector similarity support for future RAG milestones.
  - `pgcrypto` — cryptographic/UUID generation utilities (`gen_random_uuid()`).
- **Tables created:**
  - `system_metadata`:
    - `id` (`UUID`, primary key, default `gen_random_uuid()`)
    - `meta_key` (`VARCHAR(100)`, `NOT NULL`, unique constraint `uk_system_metadata_key`)
    - `meta_value` (`VARCHAR(500)`, `NOT NULL`)
    - `updated_at` (`TIMESTAMPTZ`, `NOT NULL`, default `CURRENT_TIMESTAMP`)
- **Seeded baseline metadata:**
  - `schema.baseline.version` = `0.1.0`
  - `platform.affiliation` = `independent-non-government-advisory`
