# MindShelf

### Your knowledge, organized. Your questions, answered.

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-6DB33F)
![Spring AI](https://img.shields.io/badge/Spring%20AI-2.1.0-6DB33F)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-336791)
![pgvector](https://img.shields.io/badge/pgvector-Vector%20Search-blue)
![Tests](https://img.shields.io/badge/Tests-753%20Passing-brightgreen)
![Status](https://img.shields.io/badge/Status-In%20Development-yellow)

## Overview

MindShelf is an AI-powered personal knowledge assistant designed to help users capture, organize, understand and retrieve information from their personal knowledge library.

Instead of searching through scattered bookmarks, articles, notes and saved resources, users can store their knowledge in one place and ask natural-language questions about it.

MindShelf combines traditional backend engineering with Retrieval-Augmented Generation (RAG), semantic search and secure user-level data isolation.

## The Problem

People consume large amounts of information every day through articles, documentation, tutorials, social media and online resources.

However, saving information does not necessarily make it easy to retrieve or understand later.

Common problems include:

- Forgotten bookmarks and saved articles.
- Information scattered across multiple platforms.
- Difficulty finding previously read content.
- Keyword-based search that misses relevant information.
- Repeatedly reading the same resources.
- Difficulty connecting related pieces of knowledge.

MindShelf aims to transform saved information into a searchable, AI-assisted personal knowledge library.

## Core Features

### Personal Knowledge Management

- Create, retrieve, update and delete knowledge items.
- Store original content and source URLs.
- Maintain independent knowledge libraries for authenticated users.
- Track summarization and indexing states.

### Webpage Capture

- Capture content directly from webpage URLs.
- Extract readable webpage content.
- Preserve the original source information.
- Validate URLs and redirected destinations.
- Automatically process captured knowledge.

### AI-Powered Summarization

- Generate concise summaries of saved knowledge.
- Use Spring AI for text generation.
- Track successful and failed processing operations.
- Regenerate summaries when relevant content changes.

### Semantic Search

- Search knowledge using natural-language queries.
- Generate vector embeddings from knowledge chunks.
- Retrieve relevant content using cosine similarity.
- Consolidate duplicate knowledge matches.
- Filter results using authenticated ownership.

### Retrieval-Augmented Generation

- Ask questions about personal knowledge.
- Retrieve relevant knowledge before generating answers.
- Construct grounded prompts using authorized context.
- Return answers with associated knowledge sources.
- Return a fallback response when relevant context is unavailable.

### Authentication and Security

- User registration and login.
- JWT-based stateless authentication.
- Argon2id password hashing.
- Secure refresh token generation and hashing.
- Refresh token rotation and reuse detection.
- Role-based authorization.
- User-level knowledge and vector isolation.
- Concurrent token lifecycle protection.

## How MindShelf Works

```mermaid
flowchart LR
    A[Articles and Notes] --> B[Knowledge Capture]
    B --> C[Knowledge Storage]
    C --> D[AI Summarization]
    C --> E[Content Chunking]
    E --> F[Embedding Generation]
    F --> G[pgvector]

    H[User Question] --> I[Semantic Retrieval]
    G --> I
    I --> J[Ownership Verification]
    J --> K[Context Construction]
    K --> L[AI Generation]
    L --> M[Answer with Sources]
```

MindShelf stores original knowledge, generates summaries and indexes content as vector embeddings.

When a user asks a question, the application retrieves relevant authorized knowledge and supplies it to the AI model as context for generating an answer.

## System Architecture

MindShelf currently follows a modular monolithic backend architecture.

The application separates responsibilities into focused packages while maintaining a single deployable Spring Boot application.

```mermaid
flowchart TD
    A[Postman / API Client] --> B[Spring Boot REST API]

    C[React Web Application - Planned] -.-> B
    D[Chrome Extension - Planned] -.-> B

    B --> E[Spring Security]
    E --> F[Authentication and Authorization]

    F --> G[Knowledge Management]
    F --> H[Webpage Capture]
    F --> I[Semantic Search]
    F --> J[RAG Service]

    H --> G
    G --> K[Knowledge Processing]
    K --> L[Summarization]
    K --> M[Chunking and Indexing]

    L --> N[Spring AI]
    M --> N
    J --> I
    J --> N

    N --> O[Google Gemini]

    G --> P[(PostgreSQL)]
    F --> P
    M --> Q[(pgvector)]
    I --> Q
    I --> P
```

PostgreSQL and pgvector operate within the same database infrastructure.

The modular monolithic approach reduces operational complexity while maintaining clear application boundaries.

Independent services may be introduced in the future if justified by scalability or operational requirements.

## Technology Stack

### Backend

| Technology | Purpose |
|---|---|
| Java 21 | Application development |
| Spring Boot 4.2.1 | Backend framework |
| Spring MVC | REST API development |
| Spring Security | Authentication and authorization |
| Spring Data JPA | Database persistence |
| Hibernate | Object-relational mapping |
| Jakarta Validation | Request validation |
| Lombok | Boilerplate reduction |
| Maven | Dependency and build management |
| Jsoup | Webpage content extraction |

### Artificial Intelligence

| Technology | Purpose |
|---|---|
| Spring AI 2.1.0 | AI integration |
| ChatClient | AI text generation |
| Google Gemini | Chat and embedding models |
| TokenTextSplitter | Knowledge content chunking |
| Retrieval-Augmented Generation | Context-aware question answering |
| Vector similarity search | Semantic knowledge retrieval |

### Database

| Technology | Purpose |
|---|---|
| PostgreSQL | Relational data storage |
| pgvector | Vector embedding storage |
| HNSW | Approximate nearest-neighbour indexing |
| Cosine distance | Vector similarity calculation |

### Security

| Technology | Purpose |
|---|---|
| JWT | Stateless access tokens |
| HS256 | JWT signing |
| Argon2id | Password hashing |
| SHA-256 | Refresh token hashing |
| SecureRandom | Secure token generation |
| Pessimistic locking | Concurrent token lifecycle protection |

### Testing and Development

| Technology | Purpose |
|---|---|
| JUnit 5 | Automated testing |
| Mockito | Dependency mocking |
| MockMvc | REST API testing |
| Spring Security Test | Security testing |
| Maven Surefire | Test execution |
| Docker | Local database infrastructure |
| Postman | Manual API testing |
| Git and GitHub | Version control |

### Planned Technologies

| Technology | Intended purpose |
|---|---|
| React | Web application |
| Chrome Manifest V3 | Browser extension |
| Flyway | Version-controlled database migrations |
| GitHub Actions | Continuous integration |
| Testcontainers | Automated test infrastructure |
| JaCoCo | Code coverage reporting |

## Backend Modules

| Module | Responsibility |
|---|---|
| auth | Authentication, authorization and token management |
| knowledge | Personal knowledge management and processing |
| capture | Webpage content extraction |
| ai | AI text generation and embedding integration |
| retrieval | Semantic search and relevant knowledge retrieval |
| rag | Context construction and question answering |
| exception | Centralized application error handling |

The backend is organized around application responsibilities to maintain separation of concerns and support incremental development.

## RAG Pipeline

```mermaid
flowchart TD
    A[Authenticated User Question] --> B[Generate Query Embedding]
    B --> C[User-Scoped Vector Search]
    C --> D[Validate Vector Metadata]
    D --> E[Verify Relational Ownership]
    E --> F[Filter Completed Knowledge]
    F --> G[Rank and Deduplicate Results]
    G --> H{Relevant Knowledge Found?}

    H -->|No| I[Return Fallback Response]
    H -->|Yes| J[Construct Grounded Prompt]
    J --> K[Generate AI Answer]
    K --> L[Return Answer and Sources]
```

### Retrieval Configuration

| Property | Value |
|---|---|
| Embedding dimensions | 768 |
| Vector index | HNSW |
| Distance type | Cosine distance |
| Default similarity threshold | 0.60 |
| Default retrieval limit | 5 |
| Maximum RAG context length | 12,000 characters |

MindShelf validates ownership at both the vector retrieval and relational database levels before supplying knowledge to the AI model.

AI-generated answers are intended to be grounded in retrieved knowledge but are not guaranteed to be factually correct.

## REST API

All application REST APIs use the versioned prefix:

`/api/v1`

### Health

| Method | Endpoint | Authentication |
|---|---|---|
| GET | /api/v1/health | Public |

### Authentication

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/v1/auth/register | Register a new user |
| POST | /api/v1/auth/login | Authenticate a user |
| POST | /api/v1/auth/refresh | Rotate authentication tokens |
| POST | /api/v1/auth/logout | Revoke a refresh token session |
| GET | /api/v1/auth/me | Retrieve the authenticated user |

### Knowledge Management

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/v1/knowledge-items | Create knowledge |
| GET | /api/v1/knowledge-items | Retrieve owned knowledge |
| GET | /api/v1/knowledge-items/{id} | Retrieve a knowledge item |
| PUT | /api/v1/knowledge-items/{id} | Update a knowledge item |
| DELETE | /api/v1/knowledge-items/{id} | Delete a knowledge item |

### Capture and AI

| Method | Endpoint | Description |
|---|---|---|
| POST | /api/v1/capture/webpage | Capture webpage content |
| POST | /api/v1/search | Perform semantic search |
| POST | /api/v1/ask | Generate a knowledge-grounded answer |

Protected endpoints require a valid JWT access token.

See the [API Reference](docs/api-reference.md) for request bodies, response examples, validation rules and Postman instructions.

## Example Usage

### 1. Save Knowledge

**POST** `/api/v1/knowledge-items`

```json
{
  "title": "Spring Boot Architecture",
  "sourceUrl": "https://example.com/spring-boot",
  "content": "Spring Boot simplifies Java application development through automatic configuration and starter dependencies."
}
```

### 2. Search Saved Knowledge

**POST** `/api/v1/search`

```json
{
  "query": "Java application development",
  "topK": 5
}
```

### 3. Ask a Question

**POST** `/api/v1/ask`

```json
{
  "question": "How does Spring Boot simplify application development?",
  "topK": 5
}
```

Illustrative response:

```json
{
  "question": "How does Spring Boot simplify application development?",
  "answer": "Spring Boot simplifies Java development through automatic configuration and starter dependencies. [Source 1]",
  "contextFound": true,
  "sources": [
    {
      "knowledgeItemId": 24,
      "title": "Spring Boot Architecture",
      "sourceUrl": "https://example.com/spring-boot",
      "similarityScore": 0.92
    }
  ]
}
```

These examples require an authenticated user and configured AI provider.

Response identifiers, generated answers and similarity scores are illustrative.

## Getting Started

### Prerequisites

- Java 21.
- Git.
- Docker Desktop or Docker Engine.
- PostgreSQL with pgvector support.
- Google Gemini API key for live AI operations.
- Postman or another REST API client.

The Maven Wrapper is included in the project.

### 1. Clone the Repository

```bash
git clone https://github.com/addyiez/MindShelf.git
cd MindShelf
```

### 2. Configure PostgreSQL

Provision a PostgreSQL instance with pgvector support.

The current local development configuration uses:

| Property | Value |
|---|---|
| Host | 127.0.0.1 |
| Port | 5434 |
| Development database | mindshelf |
| Test database | mindshelf_test |
| Vector table | vector_store |
| Test vector table | vector_store_test |

Create separate development and test databases.

Enable the vector extension in both databases:

```sql
CREATE EXTENSION IF NOT EXISTS vector;
```

See [Database Architecture and Migration](docs/database-migration.md) for additional database configuration and migration information.

### 3. Configure Environment Variables

| Environment variable | Purpose |
|---|---|
| POSTGRES_PASSWORD | Database authentication |
| GEMINI_API_KEY | Google Gemini authentication |
| JWT_SECRET | JWT signing secret |

The JWT secret must be Base64-encoded and contain at least 32 bytes of decoded key material.

Generate a unique signing secret for each application environment.

Never commit actual credentials or signing secrets to Git.

### 4. Configure the Application

Create the local application configuration file:

`src/main/resources/application.properties`

Configure the PostgreSQL datasource, Spring AI provider, pgvector integration and JWT properties using the application's configuration requirements.

The local configuration file containing credentials is excluded from version control.

A complete reproducible deployment configuration will be finalized during the deployment milestone.

### 5. Run the Application

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Linux or macOS:

```bash
./mvnw spring-boot:run
```

The local application runs on:

`http://localhost:8080`

### 6. Verify Application Health

Using Postman:

**Method:** GET

**URL:** `http://localhost:8080/api/v1/health`

Expected response:

```json
{
  "status": "UP",
  "application": "MindShelf"
}
```

## Automated Testing

MindShelf currently has 753 passing automated tests.

| Metric | Result |
|---|---:|
| Total tests | 753 |
| Passed | 753 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Build status | SUCCESS |

### Test Distribution

| Category | Tests |
|---|---:|
| Existing backend functionality | 226 |
| Authentication and token lifecycle | 396 |
| Knowledge item isolation | 32 |
| Webpage capture isolation | 33 |
| Semantic search isolation | 33 |
| RAG isolation | 33 |
| Total | 753 |

### Run Tests

Ensure the dedicated test database is available and the PostgreSQL password is configured.

Windows:

```powershell
.\mvnw.cmd clean test
```

Linux or macOS:

```bash
./mvnw clean test
```

The automated test suite uses mocked or deterministic AI dependencies, avoiding external AI API calls and quota consumption.

Real PostgreSQL and pgvector operations are tested where applicable.

The test count represents the verified authentication and user-isolation milestone. It is not a measured code coverage percentage.

See the [Testing Strategy](docs/testing.md) for detailed test configuration and execution instructions.

## Security Architecture

MindShelf implements multiple security layers to protect personal knowledge.

- JWT authentication.
- Role-based authorization.
- Argon2id password hashing.
- Hashed refresh token storage.
- Refresh token rotation and reuse detection.
- Transactional authentication operations.
- User-scoped relational database queries.
- User-scoped vector retrieval.
- Relational ownership verification.
- Authorized RAG context construction.
- Request validation.
- Application-level SSRF mitigations.
- Externalized secrets.

MindShelf remains under active development. Additional production security hardening is required before unrestricted public deployment.

See [Security Architecture](docs/security.md) for implemented protections, known limitations and planned mitigations.

## Key Engineering Decisions

### Modular Monolithic Architecture

A single deployable backend reduces infrastructure overhead while maintaining clear application boundaries.

Microservices will be considered only when justified by application requirements.

### PostgreSQL with pgvector

Using PostgreSQL for relational and vector storage reduces the need for separate database infrastructure and simplifies local development.

### Ownership-Aware Retrieval

Vector metadata filtering is combined with relational database ownership verification to reduce cross-user data exposure risks.

### Stateless Authentication

Short-lived JWT access tokens provide stateless request authentication, while refresh tokens support controlled session renewal.

### Deterministic AI Testing

Mocked text generation and deterministic embeddings allow application behaviour to be tested without depending on external AI services.

### Cost-Conscious Infrastructure

MindShelf is designed with low-cost deployment and accessibility in mind.

The planned Bring Your Own Key architecture will allow users to configure their own AI provider credentials while supporting a restricted demonstration experience.

Actual hosting costs and provider quotas depend on the selected services and usage limits.

## Development Roadmap

### Phase 1 — Backend Foundation

- [x] Spring Boot project setup
- [x] PostgreSQL integration
- [x] Knowledge item management
- [x] Request validation
- [x] Centralized exception handling
- [x] Automated backend testing

### Phase 2 — AI Knowledge Processing

- [x] Spring AI integration
- [x] Google Gemini integration
- [x] Webpage capture
- [x] AI summarization
- [x] Content chunking
- [x] Embedding generation
- [x] pgvector integration
- [x] Knowledge indexing lifecycle

### Phase 3 — Semantic Search and RAG

- [x] Semantic search
- [x] Similarity threshold filtering
- [x] Knowledge result deduplication
- [x] RAG prompt construction
- [x] Context-aware question answering
- [x] Source attribution
- [x] No-context fallback handling

### Phase 4 — Authentication and Security

- [x] User registration and login
- [x] JWT authentication
- [x] Password hashing
- [x] Refresh token rotation
- [x] Refresh token reuse detection
- [x] Role-based authorization
- [x] User-level knowledge ownership
- [x] Vector ownership isolation
- [x] RAG context isolation
- [x] Authentication and security integration testing
- [x] Full backend regression testing
- [x] Architecture and API documentation

### Phase 5 — Bring Your Own Key

- [ ] User-managed AI provider credentials
- [ ] Encrypted API key storage
- [ ] User-specific AI provider configuration
- [ ] User-specific embedding and generation operations
- [ ] Credential validation and replacement
- [ ] Restricted demonstration mode
- [ ] AI quota and abuse protection

### Phase 6 — Knowledge Expansion

- [ ] PDF and document ingestion
- [ ] Offline content capture
- [ ] Collections and tags
- [ ] Bookmark import
- [ ] Duplicate knowledge detection
- [ ] Pagination and filtering
- [ ] Supported video transcript ingestion

### Phase 7 — Reliability and Performance

- [ ] Background knowledge processing
- [ ] Retry mechanisms
- [ ] API rate limiting
- [ ] Circuit breakers where appropriate
- [ ] Performance optimization
- [ ] Database migration management
- [ ] Continuous integration
- [ ] Code coverage reporting

### Phase 8 — Browser Extension

- [ ] Chrome Manifest V3 extension
- [ ] One-click webpage capture
- [ ] Selected text capture
- [ ] Authenticated backend communication
- [ ] Secure session management

### Phase 9 — Web Application

- [ ] React frontend
- [ ] Authentication interface
- [ ] Personal knowledge dashboard
- [ ] Semantic search interface
- [ ] RAG question-answering interface
- [ ] AI provider settings
- [ ] Collection and tag management

### Phase 10 — Deployment

- [ ] Application containerization
- [ ] Production security hardening
- [ ] Production database configuration
- [ ] Hosted backend
- [ ] Hosted frontend
- [ ] Public demonstration environment
- [ ] Deployment documentation

## Documentation

| Document | Description |
|---|---|
| [Authentication Architecture](docs/authentication.md) | Authentication design and token lifecycle |
| [Security Architecture](docs/security.md) | Security controls, threat mitigation and limitations |
| [API Reference](docs/api-reference.md) | REST API endpoints and usage examples |
| [Database Architecture and Migration](docs/database-migration.md) | Database design, ownership migration and recovery strategy |
| [Testing Strategy](docs/testing.md) | Automated testing architecture and execution instructions |

## Project Status

MindShelf is under active development.

The core backend, AI knowledge processing, semantic search, RAG, authentication and user-isolation features have been implemented and tested.

The next major milestone is Bring Your Own Key (BYOK), followed by expanded knowledge ingestion, browser extension development, the web application and public deployment.

A publicly hosted demonstration is planned but is not currently available.

---

**MindShelf — Turning saved information into accessible knowledge.**