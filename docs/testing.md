# Testing Strategy

## 1. Overview

MindShelf follows a layered testing strategy to validate backend functionality, authentication, authorization, database persistence, AI processing and user-level data isolation.

The testing approach combines isolated unit tests with integration tests that exercise real application components and database operations.

External AI dependencies are replaced with deterministic test implementations or mocks to avoid network dependencies, API costs and quota consumption.

## 2. Verified Test Results

The complete backend regression suite has been executed successfully.

| Metric | Result |
|---|---:|
| Total tests | 753 |
| Passed | 753 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Build status | SUCCESS |

### Maven Output

```text
[INFO] Results:
[INFO]
[INFO] Tests run: 753, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] BUILD SUCCESS
```

These results represent the completed authentication and user-isolation development milestone.

The test count will evolve as additional features are implemented.

## 3. Testing Technology Stack

| Technology | Purpose |
|---|---|
| JUnit 5 | Test execution and assertions |
| Mockito | Dependency mocking and interaction verification |
| Spring Boot Test | Application integration testing |
| MockMvc | REST API testing |
| Spring Security Test | Authentication and authorization testing |
| Spring Data JPA | Repository testing |
| PostgreSQL | Real relational database testing |
| pgvector | Real vector storage and retrieval testing |
| Maven Surefire | Automated test execution |
| Postman | Manual REST API verification |

## 4. Testing Architecture

```mermaid
flowchart TD
    A[MindShelf Test Suite] --> B[Unit Tests]
    A --> C[Repository Tests]
    A --> D[Controller Tests]
    A --> E[Integration Tests]

    B --> F[Business Logic]
    B --> G[AI Processing Logic]
    C --> H[PostgreSQL Persistence]
    D --> I[REST API Contracts]
    D --> J[Request Validation]
    E --> K[Authentication Lifecycle]
    E --> L[User Isolation]
    E --> M[Vector Retrieval]
    E --> N[RAG Context Isolation]

    M --> O[Dedicated pgvector Test Table]
    N --> P[Deterministic AI Mocks]
```

## 5. Test Distribution

| Test category | Number of tests |
|---|---:|
| Existing backend functionality | 226 |
| Authentication and token lifecycle | 396 |
| Knowledge item isolation | 32 |
| Webpage capture isolation | 33 |
| Semantic search isolation | 33 |
| RAG isolation | 33 |
| Total | 753 |

The categories represent incremental development and testing milestones rather than measured code coverage percentages.

## 6. Unit Testing

Unit tests validate individual components independently of external infrastructure wherever possible.

### Areas Covered

- Knowledge item business logic.
- Knowledge summarization.
- Knowledge chunking.
- Vector indexing logic.
- Semantic search result processing.
- RAG prompt construction.
- AI response handling.
- Webpage extraction logic.
- Password encoding.
- JWT generation.
- JWT claim validation.
- Refresh token lifecycle logic.
- Authentication service operations.
- Authenticated user identity extraction.

Mockito is used to isolate dependencies and verify expected interactions.

Unit tests cover successful operations, invalid inputs, exception handling and relevant boundary conditions.

## 7. Repository Testing

Repository tests validate persistence behaviour using PostgreSQL.

### Areas Covered

- Knowledge item persistence.
- User account persistence.
- Unique email constraints.
- Refresh token persistence.
- Token hash lookups.
- Token family operations.
- User-specific knowledge queries.
- Database locking operations.

Using PostgreSQL instead of an in-memory database provides greater confidence in database-specific behaviour.

## 8. Controller Testing

Controller tests use MockMvc to validate REST API behaviour without requiring a separately running application server.

### Areas Covered

- HTTP request mappings.
- Request body deserialization.
- DTO validation.
- HTTP response status codes.
- JSON response structures.
- Authentication requirements.
- Authorization behaviour.
- Standardized error responses.
- Service interaction verification.

Controller tests isolate the application service layer where appropriate.

Spring Security test utilities provide authenticated request contexts for controller-level tests.

## 9. Authentication Integration Testing

Authentication integration tests exercise the actual authentication components, database persistence and security filter chain.

### AuthenticationIntegrationTest

Validates registration, login, authenticated profile retrieval and security-related HTTP behaviour.

Total tests: 23.

### RefreshTokenLifecycleIntegrationTest

Validates refresh token issuance, rotation, expiration, revocation, token family behaviour and reuse detection.

Total tests: 34.

### AuthenticationConcurrencyIntegrationTest

Validates concurrent authentication operations using multiple worker threads.

Total tests: 13.

Concurrency scenarios include:

- Concurrent registration using the same normalized email.
- Concurrent refresh requests using the same token.
- Independent authentication sessions.
- Independent user operations.
- Refresh and logout interactions.
- Transaction rollback behaviour.

Concurrency tests use synchronization mechanisms to encourage overlapping execution.

They do not guarantee coverage of every possible database transaction interleaving.

## 10. User Isolation Integration Testing

User isolation tests verify that authenticated users cannot access another user's private knowledge through application APIs.

These tests create independent user accounts and use actual JWT access tokens.

### 10.1 KnowledgeItemIsolationIntegrationTest

Total tests: 32.

Covered scenarios include:

- Assigning knowledge ownership during creation.
- Retrieving only owned knowledge.
- Rejecting cross-user retrieval.
- Rejecting cross-user updates.
- Rejecting cross-user deletion.
- Preserving another user's knowledge.
- Rejecting unauthenticated requests.
- Rejecting invalid authentication tokens.
- Preventing client-supplied user identity overrides.
- Enforcing knowledge ownership for administrative users.

### 10.2 WebpageCaptureIsolationIntegrationTest

Total tests: 33.

Covered scenarios include:

- Assigning captured webpages to the authenticated user.
- Independent capture operations for different users.
- Capturing identical URLs into separate user libraries.
- Preventing unauthorized access to captured knowledge.
- Preventing client-supplied ownership overrides.
- Rejecting unauthenticated requests before extraction.
- Rejecting invalid requests before extraction.
- Handling webpage extraction failures.
- Preserving another user's knowledge during failures.

The webpage extractor is mocked in these isolation tests.

Actual external webpage availability and network-level SSRF protection are not verified by this test class.

### 10.3 KnowledgeSearchIsolationIntegrationTest

Total tests: 33.

Covered scenarios include:

- Retrieving only owned indexed knowledge.
- Excluding another user's matching content.
- Excluding higher-scoring foreign knowledge.
- Handling identical content across different users.
- Validating vector ownership metadata.
- Rejecting orphaned knowledge references.
- Rejecting mismatched relational ownership.
- Excluding pending and failed knowledge.
- Preserving foreign vectors during updates and deletion.
- Validating search limits.
- Rejecting unauthorized requests before embedding generation.

These tests use real PostgreSQL and pgvector operations with deterministic mocked embeddings.

### 10.4 RagIsolationIntegrationTest

Total tests: 33.

Covered scenarios include:

- Generating answers using authorized knowledge context.
- Excluding another user's private knowledge from AI prompts.
- Preventing context reuse across independent users.
- Returning fallback responses when authorized context is unavailable.
- Validating returned knowledge sources.
- Rejecting invalid or inconsistent vector ownership metadata.
- Excluding pending and failed knowledge.
- Validating RAG question and retrieval limits.
- Rejecting unauthorized requests before AI processing.
- Handling AI generation failures.
- Enforcing the configured context length limit.

The generated AI prompt is captured and inspected to verify that foreign knowledge is not included.

The AI text generator is mocked. These tests verify application-level context isolation rather than actual model behaviour.

## 11. AI Testing Strategy

External AI services are not required for the automated regression suite.

### Text Generation

A deterministic test implementation or mocked AI text generator replaces the external provider.

This allows tests to verify:

- Successful summarization.
- Empty AI responses.
- AI provider failures.
- Knowledge processing status transitions.
- RAG prompt construction.
- Authorized context selection.
- Generation fallback behaviour.

### Embedding Generation

Embedding models are mocked to produce deterministic 768-dimensional vectors.

Test vectors represent different similarity relationships, allowing repeatable verification of:

- Exact or highly similar matches.
- Related content.
- Unrelated content.
- Similarity threshold filtering.
- Result ordering.
- User-level retrieval isolation.

### Benefits

- No external API credentials required.
- No AI API quota consumption.
- No dependency on external provider availability.
- Predictable test results.
- Repeatable failure scenarios.

### Limitations

Mocked AI services do not validate actual model quality, provider availability, real embedding relevance or resistance to prompt injection.

Live AI provider verification is performed separately through controlled manual testing.

## 12. Test Database Configuration

MindShelf uses a dedicated PostgreSQL test database.

| Property | Development | Testing |
|---|---|---|
| Database | mindshelf | mindshelf_test |
| Vector table | vector_store | vector_store_test |
| PostgreSQL host port | 5434 | 5434 |
| Hibernate schema strategy | update | create-drop |
| External AI provider | Configured provider | Mocked or disabled |
| Indexing backfill | Normally disabled | Disabled |

Development and testing share the local PostgreSQL container but use separate databases.

The test database must never contain production or important development data.

## 13. Spring Test Profiles

### test

The standard test profile configures:

- A dedicated PostgreSQL test datasource.
- Hibernate create-drop schema management.
- Disabled external AI model auto-configuration.
- Disabled default vector store auto-configuration.
- Test-specific JWT configuration.
- Disabled indexing backfill.
- Test AI implementations where applicable.

Configuration file:

`src/test/resources/application-test.properties`

### indexing-test

The indexing-test profile enables real pgvector integration using the dedicated test vector table.

Configuration file:

`src/test/resources/application-indexing-test.properties`

The profile configures:

- PostgreSQL pgvector integration.
- The vector_store_test table.
- 768-dimensional embeddings.
- HNSW indexing.
- Cosine distance.
- Vector schema initialization.

Vector integration tests activate both the test and indexing-test profiles.

## 14. Test Data Management

Integration tests use controlled test fixtures.

User-isolation tests create independent accounts with unique email addresses to avoid collisions between test cases.

Test cleanup removes associated records, including:

- Test vector records.
- Test knowledge items.
- Test refresh tokens.
- Test user accounts.

Cleanup respects database relationships and ownership boundaries.

Database identity checks provide additional protection against executing fixture operations against an unintended database.

These checks do not replace datasource verification because application context initialization can occur before test methods execute.

The current suite is intended to run sequentially. Parallel test execution against the shared test database requires additional isolation work.

## 15. Running Tests Locally

### Prerequisites

- Java 21.
- Maven Wrapper.
- Docker Desktop.
- Running PostgreSQL container with pgvector.
- Dedicated mindshelf_test database.
- Valid PostgreSQL credentials.

### Verify PostgreSQL Container

Run from PowerShell:

```powershell
docker ps --filter "name=mindshelf-postgres"
```

### Verify Test Database

```powershell
docker exec mindshelf-postgres psql -U postgres -d mindshelf_test -c "SELECT current_database();"
```

The expected database name is mindshelf_test.

### Configure Database Password

Set the PostgreSQL password securely in the current PowerShell session:

```powershell
$env:POSTGRES_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Enter PostgreSQL password" -AsSecureString)).Password
```

Do not commit actual database credentials to source control.

### Run the Complete Test Suite

Windows:

```powershell
.\mvnw.cmd clean test
```

Linux or macOS:

```bash
./mvnw clean test
```

The database password must also be available as an environment variable when running tests on Linux or macOS.

### Run a Specific Test Class

```powershell
.\mvnw.cmd "-Dtest=RagIsolationIntegrationTest" test
```

### Run Authentication Integration Tests

```powershell
.\mvnw.cmd "-Dtest=AuthenticationIntegrationTest,RefreshTokenLifecycleIntegrationTest,AuthenticationConcurrencyIntegrationTest" test
```

### Run User Isolation Integration Tests

```powershell
.\mvnw.cmd "-Dtest=KnowledgeItemIsolationIntegrationTest,WebpageCaptureIsolationIntegrationTest,KnowledgeSearchIsolationIntegrationTest,RagIsolationIntegrationTest" test
```

### Build the Application

```powershell
.\mvnw.cmd clean verify
```

The verify lifecycle includes test execution and application packaging.

## 16. Test Reports

Maven Surefire generates test execution reports in:

```text
target/surefire-reports/
```

Reports include:

- Test class names.
- Executed test counts.
- Failure details.
- Error details.
- Skipped tests.
- Execution duration.

These reports can be inspected when investigating test failures.

Generated build artifacts and test reports are excluded from source control.

## 17. Development Testing Workflow

MindShelf follows an incremental testing workflow:

1. Implement a complete logical feature or component.
2. Add or update relevant unit tests.
3. Add repository and controller tests where applicable.
4. Add integration tests for critical application flows.
5. Execute targeted tests during development.
6. Execute the complete regression suite at major milestones.
7. Resolve failures before committing completed functionality.
8. Commit and push verified changes to GitHub.

A full clean build is not required after every individual file change.

This approach balances development speed with regression confidence.

## 18. Manual API Testing

Postman is used for manual REST API verification.

Manual testing complements automated tests by validating the running application and its configured external services.

Typical manual verification includes:

- Application health.
- User registration and login.
- Authenticated profile retrieval.
- Knowledge creation and retrieval.
- Webpage capture.
- AI-generated summarization.
- Vector indexing.
- Semantic search.
- RAG question answering.
- Refresh token rotation.
- Logout.
- Cross-user access restrictions.

Request examples and authentication instructions are documented in [API Reference](api-reference.md).

## 19. Security Testing Limitations

The current test suite provides confidence in the implemented application behaviour but does not establish complete security assurance.

Important limitations include:

- Test count is not equivalent to code coverage.
- No measured code coverage percentage is currently claimed.
- Automated tests do not replace penetration testing.
- Mocked AI models do not verify real model behaviour.
- Mocked webpage extraction does not verify network-level SSRF defenses.
- Concurrency tests cannot cover every possible transaction interleaving.
- Production infrastructure security requires separate verification.
- Application-level vector ownership checks cannot establish the provenance of corrupted vector content with otherwise valid ownership identifiers.
- Performance and load testing remain separate development activities.

## 20. Future Testing Enhancements

Planned improvements include:

- JaCoCo code coverage reporting.
- GitHub Actions continuous integration.
- Testcontainers-managed database environments.
- BYOK credential encryption tests.
- User-specific AI provider isolation tests.
- API rate limiting tests.
- Background processing and retry tests.
- Database migration tests.
- Performance and load testing.
- Dependency vulnerability scanning.
- Chrome extension testing.
- Frontend component testing.
- End-to-end browser testing.
- Production deployment smoke tests.

These enhancements will be introduced alongside their corresponding application features.

## 21. Related Documentation

- [Authentication Architecture](authentication.md)
- [Security Architecture](security.md)
- [API Reference](api-reference.md)
- [Database Architecture and Migration](database-migration.md)