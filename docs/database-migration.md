# Database Architecture and Migration

## 1. Overview

MindShelf uses PostgreSQL as its primary database and pgvector for storing vector embeddings and performing semantic similarity searches.

The database supports:

- User account persistence.
- Refresh token lifecycle management.
- Personal knowledge storage.
- AI-generated summaries.
- Knowledge processing states.
- Vector embedding storage.
- User-scoped semantic retrieval.

PostgreSQL and pgvector allow MindShelf to maintain relational and vector data within a single database infrastructure.

## 2. Database Technology Stack

| Technology | Purpose |
|---|---|
| PostgreSQL | Relational data persistence |
| pgvector | Vector storage and similarity search |
| Spring Data JPA | Repository abstraction |
| Hibernate | Object-relational mapping |
| Spring AI PgVectorStore | Vector indexing and retrieval |
| HNSW | Approximate nearest-neighbour indexing |
| Docker | Reproducible local database environment |

## 3. Local Database Environment

| Property | Value |
|---|---|
| Container name | mindshelf-postgres |
| PostgreSQL version | 18.7 |
| pgvector version | 1.0.0 |
| Host | 127.0.0.1 |
| Host port | 5434 |
| Container port | 5432 |
| Development database | mindshelf |
| Test database | mindshelf_test |
| Database schema | public |

The local database port is bound to the loopback interface to avoid unnecessary external exposure.

Database credentials are supplied through environment variables and must not be committed to source control.

## 4. Database Architecture

```mermaid
erDiagram
    USERS ||--o{ KNOWLEDGE_ITEMS : owns
    USERS ||--o{ REFRESH_TOKENS : maintains
    KNOWLEDGE_ITEMS ||--o{ VECTOR_STORE : indexed_as

    USERS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password_hash
        varchar role
        timestamp created_at
        timestamp updated_at
    }

    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        uuid family_id
        timestamp expires_at
        timestamp revoked_at
        timestamp created_at
    }

    KNOWLEDGE_ITEMS {
        bigint id PK
        bigint user_id FK
        varchar title
        varchar source_url
        text content
        text summary
        varchar status
        varchar indexing_status
        timestamp created_at
        timestamp updated_at
    }

    VECTOR_STORE {
        uuid id PK
        text content
        json metadata
        vector embedding
    }
```

The relationship between knowledge items and vector records is logical and maintained through vector metadata. It is not a relational foreign key constraint.

The diagram represents the application data model rather than a complete physical database schema export.

## 5. Database Tables

### 5.1 Users

Table: `users`

Stores registered user accounts and authorization information.

| Column | Purpose |
|---|---|
| id | Unique user identifier |
| name | User display name |
| email | Unique normalized email address |
| password_hash | Argon2id password hash |
| role | USER or ADMIN |
| created_at | Account creation timestamp |
| updated_at | Last modification timestamp |

Security considerations:

- Email addresses are normalized before persistence.
- Email uniqueness is enforced at the database level.
- Plaintext passwords are never stored.
- New accounts receive the USER role by default.

### 5.2 Refresh Tokens

Table: `refresh_tokens`

Stores hashed refresh tokens and session lifecycle information.

| Column | Purpose |
|---|---|
| id | Unique token record identifier |
| user_id | Associated user |
| token_hash | Unique SHA-256 token hash |
| family_id | Refresh token session family |
| expires_at | Token expiration timestamp |
| revoked_at | Token revocation timestamp |
| created_at | Token creation timestamp |

Indexes support lookups using user identifiers, token hashes, expiration timestamps and token family identifiers.

Database transactions and pessimistic locking protect concurrent token lifecycle operations.

Only refresh token hashes are persisted. Original refresh token values are not stored.

### 5.3 Knowledge Items

Table: `knowledge_items`

Stores user-owned personal knowledge.

| Column | Purpose |
|---|---|
| id | Unique knowledge item identifier |
| user_id | Knowledge owner |
| title | Knowledge title |
| source_url | Optional original source URL |
| content | Captured or manually supplied content |
| summary | AI-generated summary |
| status | Summarization status |
| indexing_status | Vector indexing status |
| created_at | Creation timestamp |
| updated_at | Last modification timestamp |

The user_id column is non-nullable and references the users table.

Knowledge ownership is established during creation and cannot be reassigned through normal knowledge update operations.

An index on user_id supports ownership-aware database queries.

### 5.4 Vector Store

Table: `vector_store`

Stores vector embeddings generated from knowledge chunks.

| Column | Purpose |
|---|---|
| id | Unique vector identifier |
| content | Indexed knowledge chunk |
| metadata | Knowledge ownership and chunk information |
| embedding | Numerical vector representation |

The vector table is managed through Spring AI PgVectorStore.

Each knowledge item may produce multiple vector records depending on its content length and chunking behaviour.

## 6. Vector Database Configuration

| Property | Value |
|---|---|
| Vector store | PostgreSQL pgvector |
| Embedding dimensions | 768 |
| Index type | HNSW |
| Distance type | Cosine distance |
| Development vector table | vector_store |
| Integration test vector table | vector_store_test |

### Vector Metadata

Each indexed knowledge chunk contains metadata identifying its owner and source knowledge item.

```json
{
  "userId": 1,
  "knowledgeItemId": 24,
  "title": "Spring Boot Architecture",
  "sourceUrl": "https://example.com/spring-boot",
  "chunkIndex": 0,
  "totalChunks": 2
}
```

The identifiers and content shown above are illustrative.

The sourceUrl metadata field is optional.

Both userId and knowledgeItemId are used to scope vector deletion and replacement.

Semantic retrieval filters vectors by authenticated user identity and verifies the associated knowledge records against relational database ownership.

### Embedding Compatibility

Stored vectors and query embeddings must use compatible embedding models and dimensions.

Changing the embedding model may require reindexing existing knowledge, even when the new model produces vectors with the same dimensions.

Changing vector dimensions may require a separate vector table or a controlled schema migration.

## 7. Database Evolution

MindShelf's database architecture evolved through several development milestones.

| Milestone | Database changes |
|---|---|
| Initial backend | Created knowledge_items |
| AI summarization | Added summary and processing status |
| Vector indexing | Introduced pgvector and vector_store |
| Indexing lifecycle | Added indexing_status |
| Authentication | Introduced users and refresh_tokens |
| User isolation | Added user_id ownership to knowledge_items |
| Vector isolation | Added userId to vector metadata |
| Ownership migration | Assigned existing knowledge to its designated owner |
| Ownership enforcement | Applied non-null ownership constraint |

These changes were implemented incrementally during local development.

A version-controlled database migration framework is planned before production deployment.

## 8. User Ownership Migration

Before authentication was introduced, existing knowledge items did not have user ownership.

Introducing authenticated access required migrating these records to a designated user account and rebuilding their vector embeddings.

### Migration Objectives

- Preserve existing knowledge content and summaries.
- Assign existing knowledge to its verified owner.
- Remove obsolete vectors without ownership metadata.
- Rebuild vectors with authenticated ownership metadata.
- Prevent unowned knowledge from remaining in the database.
- Enforce a non-null ownership constraint.

### Migration Procedure

The following procedure documents the migration approach used during development.

It is not an executable migration script. Database identifiers and ownership mappings must be verified separately for each environment.

1. Stop application writes.
2. Create a database backup.
3. Introduce the user ownership relationship.
4. Identify existing knowledge records without owners.
5. Verify the intended owner of each existing record.
6. Assign ownership using an explicit, verified mapping.
7. Mark affected knowledge items as pending for indexing.
8. Remove obsolete vectors associated with the migrated records.
9. Validate the relational ownership changes.
10. Commit the database transaction.
11. Reindex the migrated knowledge.
12. Validate the new vector ownership metadata.
13. Apply the non-null ownership constraint.
14. Disable temporary backfill configuration.

The development migration was completed for five existing knowledge items.

Existing summaries were preserved, and the migrated knowledge was successfully reindexed.

Environment-specific account details and record identifiers are intentionally excluded from this documentation.

## 9. Migration Verification

The following read-only SQL queries can help verify ownership consistency.

### Check for Unowned Knowledge

```sql
SELECT COUNT(*) AS unowned_items
FROM knowledge_items
WHERE user_id IS NULL;
```

Expected result after migration: zero.

### Check Knowledge Ownership Distribution

```sql
SELECT user_id, COUNT(*) AS knowledge_count
FROM knowledge_items
GROUP BY user_id
ORDER BY user_id;
```

This query helps verify that knowledge has been assigned to the intended accounts.

### Check Indexing Status Distribution

```sql
SELECT indexing_status, COUNT(*) AS item_count
FROM knowledge_items
GROUP BY indexing_status
ORDER BY indexing_status;
```

### Check Missing Vector Ownership Metadata

```sql
SELECT COUNT(*) AS invalid_vectors
FROM vector_store
WHERE metadata->>'userId' IS NULL
   OR metadata->>'knowledgeItemId' IS NULL;
```

Expected result for fully migrated vectors: zero.

### Check Vector and Relational Ownership Consistency

```sql
SELECT COUNT(*) AS inconsistent_vectors
FROM vector_store v
WHERE NOT EXISTS (
    SELECT 1
    FROM knowledge_items k
    WHERE k.id::text = v.metadata->>'knowledgeItemId'
      AND k.user_id::text = v.metadata->>'userId'
);
```

Expected result for a consistent vector store: zero.

### Check Embedding Dimensions

```sql
SELECT vector_dims(embedding) AS dimensions,
       COUNT(*) AS vector_count
FROM vector_store
GROUP BY vector_dims(embedding);
```

Expected dimensions for the current configuration: 768.

### Check Ownership Constraint

```sql
SELECT column_name, is_nullable
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name = 'knowledge_items'
  AND column_name = 'user_id';
```

Expected is_nullable value: NO.

These checks verify selected structural and ownership properties. They do not independently verify the semantic correctness or provenance of every stored vector.

## 10. Knowledge Reindexing

Knowledge reindexing is required when:

- Knowledge content changes.
- Knowledge title changes.
- Source URL metadata changes.
- Existing knowledge receives ownership metadata.
- An embedding model migration requires new vectors.
- Existing vectors become outdated or inconsistent.

The indexing pipeline performs the following operations:

```mermaid
flowchart TD
    A[Owned Knowledge Item] --> B[Validate Knowledge and Owner]
    B --> C[Split Content into Chunks]
    C --> D[Attach Ownership Metadata]
    D --> E[Delete Existing Owned Vectors]
    E --> F[Generate and Store Embeddings]
    F --> G{Indexing Successful?}
    G -->|Yes| H[COMPLETED]
    G -->|No| I[FAILED]
```

Vector replacement is transactional within the indexing service.

Summarization and indexing states are maintained separately from the knowledge item itself.

A failed AI processing operation does not necessarily mean that the underlying knowledge item was not saved.

## 11. Indexing Backfill

MindShelf includes a configurable indexing backfill runner for processing pending knowledge items.

```properties
mindshelf.indexing.backfill.enabled=false
```

Backfill is disabled by default during normal development.

When explicitly enabled, the runner processes pending knowledge items with assigned owners.

The backfill operation should be enabled only after verifying:

- The target database.
- Knowledge ownership consistency.
- Embedding model compatibility.
- AI provider availability.
- Available API quota.
- Database backup availability.

Backfill can consume AI provider embedding quota.

The current runner is intended for controlled development and migration operations. A durable background job system with retry and concurrency controls is planned for future development.

## 12. Database Backup Strategy

Backups should be created before:

- Database schema migrations.
- Ownership changes.
- Large-scale vector reindexing.
- PostgreSQL upgrades.
- Embedding model migrations.
- Production deployment changes.

### Create a Local Backup

Run the following commands from PowerShell in the project directory.

Create a local backup directory:

```powershell
New-Item -ItemType Directory -Path backups -Force
```

Create a PostgreSQL custom-format backup inside the container:

```powershell
docker exec mindshelf-postgres pg_dump -U postgres -d mindshelf -Fc -f /tmp/mindshelf-backup.dump
```

Copy the backup to the host:

```powershell
docker cp mindshelf-postgres:/tmp/mindshelf-backup.dump ./backups/mindshelf-backup.dump
```

The commands assume that the configured PostgreSQL authentication method permits the database connection. Supply credentials securely if required.

### Inspect the Backup Archive

```powershell
docker exec mindshelf-postgres pg_restore --list /tmp/mindshelf-backup.dump
```

This verifies that the archive can be read and lists its contents.

It does not prove that a complete database restore will succeed.

### Backup Security

Database backups may contain:

- User account information.
- Password hashes.
- Refresh token hashes.
- Private knowledge content.
- AI-generated summaries.
- Vector embeddings.

Backups must be stored securely and excluded from Git.

Temporary backup files should be removed from the container after the host copy has been verified and securely retained.

Production backups should use encryption, access restrictions and a defined retention policy.

## 13. Database Recovery Strategy

Database recovery must be tested using a separate recovery database or isolated PostgreSQL instance.

A recovery exercise should include:

1. Provisioning a compatible PostgreSQL and pgvector environment.
2. Restoring the backup into an isolated database.
3. Verifying table structure and constraints.
4. Checking user and knowledge record counts.
5. Validating ownership relationships.
6. Checking vector dimensions and metadata.
7. Running application smoke tests.
8. Documenting recovery results.

A backup should not be considered fully recovery-verified until an actual restore has been successfully tested.

Never restore over the active development or production database without a reviewed recovery plan.

## 14. Test Database Isolation

MindShelf uses a dedicated PostgreSQL database for automated tests.

| Environment | Database | Vector table |
|---|---|---|
| Development | mindshelf | vector_store |
| Automated testing | mindshelf_test | vector_store_test |

The test profile uses Hibernate create-drop for relational schema management.

The indexing-test profile enables the dedicated pgvector test table.

Automated integration tests use deterministic mocked embeddings and mocked AI text generation.

This allows real PostgreSQL and pgvector behaviour to be tested without consuming external AI provider quota.

Integration tests include database identity checks before test data manipulation.

These checks complement configuration validation but do not prevent schema initialization from occurring before the test methods execute.

The test datasource must always be verified before running Maven tests.

Never configure the test profile to use the development or production database.

## 15. Schema Management Strategy

### Current Development Approach

Hibernate schema updates are used during local development.

```properties
spring.jpa.hibernate.ddl-auto=update
```

This simplifies incremental schema changes while the application is under active development.

However, automatic schema updates are not a substitute for controlled production database migrations.

### Planned Production Approach

MindShelf will introduce version-controlled database migrations using a migration framework such as Flyway.

The planned approach includes:

- Versioned SQL migration scripts.
- Explicit schema changes.
- Migration history tracking.
- Reviewed data migration procedures.
- Pre-deployment backup verification.
- Compatibility checks.
- Controlled rollback or recovery procedures.
- Hibernate schema validation.

The intended production Hibernate configuration is:

```properties
spring.jpa.hibernate.ddl-auto=validate
```

Flyway integration and production migration scripts are not yet implemented.

## 16. Database Security Considerations

Current protections include:

- Non-null knowledge ownership.
- Foreign key relationships.
- Unique account email constraints.
- Unique refresh token hash constraints.
- Ownership-aware repository queries.
- User-scoped vector metadata filtering.
- Transactional vector replacement.
- Pessimistic locking for authentication operations.
- Separate development and test databases.

Additional production requirements include:

- Least-privilege database accounts.
- Encrypted database connections.
- Restricted network access.
- Secure backup storage.
- Connection pool configuration.
- Database monitoring.
- Migration automation.
- Recovery testing.

Database row-level security is not currently implemented.

## 17. Future Database Enhancements

Planned database changes include:

- Encrypted user-provided AI provider credentials for BYOK.
- Collection and tag management.
- Document ingestion metadata.
- Knowledge deduplication.
- Pagination and additional query indexes.
- Background processing jobs.
- Retry and processing history.
- Refresh token cleanup.
- Database migration versioning.
- Production backup automation.

These enhancements will be introduced incrementally as the application evolves.

## 18. Related Documentation

- [Authentication Architecture](authentication.md)
- [Security Architecture](security.md)
- [API Reference](api-reference.md)