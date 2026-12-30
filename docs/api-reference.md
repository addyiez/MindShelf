# API Reference

## 1. Overview

MindShelf provides versioned REST APIs for authentication, personal knowledge management, webpage capture, semantic search and retrieval-augmented generation.

### Base URL

Local development:

```text
http://localhost:8080/api/v1
```

### Content Type

Requests containing JSON bodies must include:

```http
Content-Type: application/json
```

### Authentication

Protected endpoints require a valid JWT access token.

```http
Authorization: Bearer <access-token>
```

User identity is derived from the validated access token. Clients do not need to supply a user ID when accessing personal knowledge.

All identifiers, tokens, timestamps, generated summaries and similarity scores shown in this document are illustrative.

## 2. Endpoint Summary

| Method | Endpoint | Authentication | Success status |
|---|---|---|---|
| GET | /api/v1/health | Public | 200 |
| POST | /api/v1/auth/register | Public | 201 |
| POST | /api/v1/auth/login | Public | 200 |
| POST | /api/v1/auth/refresh | Refresh token | 200 |
| POST | /api/v1/auth/logout | Refresh token | 204 |
| GET | /api/v1/auth/me | Access token | 200 |
| POST | /api/v1/knowledge-items | Access token | 201 |
| GET | /api/v1/knowledge-items | Access token | 200 |
| GET | /api/v1/knowledge-items/{id} | Access token | 200 |
| PUT | /api/v1/knowledge-items/{id} | Access token | 200 |
| DELETE | /api/v1/knowledge-items/{id} | Access token | 204 |
| POST | /api/v1/capture/webpage | Access token | 201 |
| POST | /api/v1/search | Access token | 200 |
| POST | /api/v1/ask | Access token | 200 |

## 3. Health API

### 3.1 Application Health

**Method:** GET

**Endpoint:** `/api/v1/health`

**Authentication:** Not required

**Response:** 200 OK

```json
{
  "status": "UP",
  "application": "MindShelf"
}
```

Spring Boot Actuator also exposes a health endpoint at `/actuator/health`.

## 4. Authentication APIs

### 4.1 Register User

Creates a new user account and returns authentication tokens.

**Method:** POST

**Endpoint:** `/api/v1/auth/register`

**Authentication:** Not required

**Request body:**

```json
{
  "name": "MindShelf User",
  "email": "user@example.com",
  "password": "Example@Password123"
}
```

#### Validation

| Field | Requirements |
|---|---|
| name | Required, maximum 100 characters |
| email | Required, valid email, maximum 254 characters |
| password | Required, between 8 and 128 characters |

The password must contain an uppercase letter, lowercase letter, number and supported special character.

Supported special characters for the composition requirement: `@#$%!&*`

**Response:** 201 Created

```json
{
  "accessToken": "<access-token>",
  "refreshToken": "<refresh-token>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "refreshTokenExpiresAt": "2027-01-07T10:00:00Z",
  "user": {
    "id": 1,
    "name": "MindShelf User",
    "email": "user@example.com",
    "role": "USER",
    "createdAt": "2026-12-31T10:00:00Z"
  }
}
```

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Request validation failed |
| 409 | Email address already registered |

### 4.2 Login

Authenticates an existing user and creates a new token session.

**Method:** POST

**Endpoint:** `/api/v1/auth/login`

**Authentication:** Not required

**Request body:**

```json
{
  "email": "user@example.com",
  "password": "Example@Password123"
}
```

**Response:** 200 OK

Returns the same authentication response structure as registration.

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Invalid request |
| 401 | Invalid credentials |

### 4.3 Refresh Authentication Tokens

Rotates an existing refresh token and issues a new access token.

**Method:** POST

**Endpoint:** `/api/v1/auth/refresh`

**Authentication:** Refresh token in request body

**Request body:**

```json
{
  "refreshToken": "<current-refresh-token>"
}
```

**Response:** 200 OK

Returns the authentication response structure with replacement tokens.

The client must replace its previously stored access and refresh tokens with the newly issued values.

Refresh token rotation preserves the original token family's expiration deadline.

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Missing or incorrectly formatted refresh token |
| 401 | Unknown, expired, revoked or reused refresh token |

### 4.4 Logout

Revokes the refresh token family associated with the supplied refresh token.

**Method:** POST

**Endpoint:** `/api/v1/auth/logout`

**Authentication:** Refresh token in request body

**Request body:**

```json
{
  "refreshToken": "<current-refresh-token>"
}
```

**Response:** 204 No Content

The response does not contain a body.

Logout is idempotent. Clients must remove their locally stored tokens after logout.

Previously issued access tokens remain valid until expiration.

### 4.5 Get Current User

Returns the authenticated user's account information.

**Method:** GET

**Endpoint:** `/api/v1/auth/me`

**Authentication:** Access token required

**Response:** 200 OK

```json
{
  "id": 1,
  "name": "MindShelf User",
  "email": "user@example.com",
  "role": "USER",
  "createdAt": "2026-12-31T10:00:00Z"
}
```

**Possible error:** 401 Unauthorized

## 5. Knowledge Management APIs

All knowledge management operations are scoped to the authenticated user.

### 5.1 Create Knowledge Item

Creates a knowledge item and attempts summarization and vector indexing.

**Method:** POST

**Endpoint:** `/api/v1/knowledge-items`

**Authentication:** Access token required

**Request body:**

```json
{
  "title": "Spring Boot Architecture",
  "sourceUrl": "https://example.com/spring-boot",
  "content": "Spring Boot simplifies Java application development through automatic configuration and starter dependencies."
}
```

#### Validation

| Field | Requirements |
|---|---|
| title | Required, maximum 500 characters |
| sourceUrl | Optional, maximum 2048 characters |
| content | Required, must not be blank |

**Response:** 201 Created

```json
{
  "id": 24,
  "title": "Spring Boot Architecture",
  "sourceUrl": "https://example.com/spring-boot",
  "content": "Spring Boot simplifies Java application development through automatic configuration and starter dependencies.",
  "summary": "Spring Boot simplifies Java development using automatic configuration and starters.",
  "status": "COMPLETED",
  "indexingStatus": "COMPLETED",
  "createdAt": "2026-12-31T10:05:00Z",
  "updatedAt": "2026-12-31T10:05:01Z"
}
```

A successful creation response does not guarantee successful AI processing. Summarization and indexing outcomes are represented by their respective status fields.

#### Processing States

| Status | Meaning |
|---|---|
| PENDING | Processing has not started |
| PROCESSING | Processing is in progress |
| COMPLETED | Processing completed successfully |
| FAILED | Processing failed |

The `status` field represents summarization state.

The `indexingStatus` field represents vector indexing state.

### 5.2 Get All Knowledge Items

Returns knowledge items belonging to the authenticated user.

**Method:** GET

**Endpoint:** `/api/v1/knowledge-items`

**Authentication:** Access token required

**Response:** 200 OK

Returns an array of knowledge item response objects.

An empty knowledge library returns:

```json
[]
```

Pagination and collection-based filtering are planned enhancements.

### 5.3 Get Knowledge Item by ID

Returns a specific knowledge item owned by the authenticated user.

**Method:** GET

**Endpoint:** `/api/v1/knowledge-items/{id}`

**Example:** `/api/v1/knowledge-items/24`

**Authentication:** Access token required

**Response:** 200 OK

Returns the knowledge item response object.

#### Possible errors

| Status | Reason |
|---|---|
| 401 | Missing or invalid access token |
| 404 | Knowledge item does not exist or belongs to another user |

### 5.4 Update Knowledge Item

Updates an existing knowledge item belonging to the authenticated user.

**Method:** PUT

**Endpoint:** `/api/v1/knowledge-items/{id}`

**Authentication:** Access token required

**Request body:**

```json
{
  "title": "Updated Spring Boot Architecture",
  "sourceUrl": "https://example.com/spring-boot",
  "content": "Spring Boot provides automatic configuration, embedded servers and production-ready application monitoring."
}
```

The request uses the same validation rules as knowledge creation.

**Response:** 200 OK

Returns the updated knowledge item response object.

Changes to the title or content trigger summarization and reindexing.

Changes to the source URL trigger reindexing without requiring a new summary.

Unchanged knowledge does not require unnecessary AI processing.

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Request validation failed |
| 401 | Missing or invalid access token |
| 404 | Knowledge item missing or inaccessible |

### 5.5 Delete Knowledge Item

Deletes an owned knowledge item and its associated vector embeddings.

**Method:** DELETE

**Endpoint:** `/api/v1/knowledge-items/{id}`

**Authentication:** Access token required

**Response:** 204 No Content

#### Possible errors

| Status | Reason |
|---|---|
| 401 | Missing or invalid access token |
| 404 | Knowledge item missing or inaccessible |

## 6. Webpage Capture API

### 6.1 Capture Webpage

Extracts usable content from a webpage and stores it in the authenticated user's knowledge library.

**Method:** POST

**Endpoint:** `/api/v1/capture/webpage`

**Authentication:** Access token required

**Request body:**

```json
{
  "url": "https://spring.io/projects/spring-boot"
}
```

#### Validation and Restrictions

- URL is required.
- Maximum URL length is 2048 characters.
- Only HTTP and HTTPS schemes are supported.
- Restricted local and private destinations are rejected.
- Redirect destinations are validated before being followed.

**Response:** 201 Created

Returns the standard knowledge item response object containing the extracted title, resolved source URL, content, summary and processing states.

The extracted webpage content is determined by the backend rather than supplied by the client.

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Invalid or restricted URL |
| 401 | Missing or invalid access token |
| 422 | Webpage contains no usable content |
| 502 | Upstream webpage retrieval failed |
| 504 | Webpage retrieval timed out |

Webpage capture is subject to external website availability, access restrictions and extraction limitations.

## 7. Semantic Search API

### 7.1 Search Personal Knowledge

Retrieves relevant indexed knowledge using vector similarity search.

**Method:** POST

**Endpoint:** `/api/v1/search`

**Authentication:** Access token required

**Request body:**

```json
{
  "query": "How does Spring Boot simplify application development?",
  "topK": 5
}
```

#### Validation

| Field | Requirements |
|---|---|
| query | Required, maximum 1000 characters |
| topK | Optional, between 1 and 20, defaults to 5 |

**Response:** 200 OK

```json
[
  {
    "knowledgeItemId": 24,
    "title": "Spring Boot Architecture",
    "sourceUrl": "https://example.com/spring-boot",
    "matchedContent": "Spring Boot simplifies Java application development through automatic configuration.",
    "similarityScore": 0.92
  }
]
```

#### Search Behaviour

- Results are restricted to the authenticated user's knowledge.
- Only successfully indexed knowledge is eligible.
- Vector similarity is calculated using cosine distance.
- The default similarity threshold is 0.60.
- Duplicate knowledge item matches are consolidated.
- Results are ordered by descending similarity score.
- The response contains at most the requested number of knowledge items.

Similarity scores are relevance measurements, not probabilities or guarantees of correctness.

When no relevant authorized knowledge is found, the response is:

```json
[]
```

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Invalid query or retrieval limit |
| 401 | Missing or invalid access token |

## 8. Retrieval-Augmented Generation API

### 8.1 Ask a Question

Generates a context-aware answer using the authenticated user's saved knowledge.

**Method:** POST

**Endpoint:** `/api/v1/ask`

**Authentication:** Access token required

**Request body:**

```json
{
  "question": "What are the benefits of Spring Boot?",
  "topK": 5
}
```

#### Validation

| Field | Requirements |
|---|---|
| question | Required, maximum 1000 characters |
| topK | Optional, between 1 and 10, defaults to 5 |

**Response:** 200 OK

```json
{
  "question": "What are the benefits of Spring Boot?",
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

#### No Relevant Context

If no relevant authorized knowledge is available, MindShelf returns a fallback response without invoking AI text generation.

```json
{
  "question": "What are the benefits of Spring Boot?",
  "answer": "I couldn't find relevant information in your saved knowledge to answer this question.",
  "contextFound": false,
  "sources": []
}
```

Semantic retrieval may still require an embedding operation.

#### RAG Behaviour

- Questions are trimmed before processing.
- Retrieval is scoped to the authenticated user.
- Foreign knowledge is excluded from the selected context.
- Knowledge context is limited to 12,000 characters.
- Sources correspond to knowledge included in the generation prompt.
- The AI model is instructed to ground answers in supplied context.
- Generated answers may contain inaccuracies and should be checked against the original sources.

#### Possible errors

| Status | Reason |
|---|---|
| 400 | Invalid question or retrieval limit |
| 401 | Missing or invalid access token |
| 502 | AI text generation failed or returned an empty answer |

## 9. Standard Error Response

MindShelf uses a standardized error response structure for handled application exceptions.

### Validation Error Example

```json
{
  "timestamp": "2026-12-31T10:10:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Request validation failed",
  "path": "/api/v1/knowledge-items",
  "validationErrors": {
    "title": "Title is required",
    "content": "Content is required"
  }
}
```

### Authentication Error Example

```json
{
  "timestamp": "2026-12-31T10:10:00Z",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentication is required or the access token is invalid",
  "path": "/api/v1/knowledge-items",
  "validationErrors": {}
}
```

### HTTP Status Reference

| Status | Meaning |
|---|---|
| 200 OK | Request completed successfully |
| 201 Created | Resource created successfully |
| 204 No Content | Request completed without a response body |
| 400 Bad Request | Invalid request data |
| 401 Unauthorized | Missing or invalid authentication |
| 403 Forbidden | Insufficient permissions |
| 404 Not Found | Resource missing or inaccessible |
| 409 Conflict | Duplicate account |
| 422 Unprocessable Content | No usable webpage content |
| 502 Bad Gateway | Handled upstream retrieval or generation failure |
| 504 Gateway Timeout | Upstream webpage retrieval timed out |

These status codes describe the documented application flows. Unexpected infrastructure failures may produce additional error responses.

## 10. Postman Testing

Postman can be used to manually test MindShelf APIs.

### Environment Variables

| Variable | Example value |
|---|---|
| baseUrl | http://localhost:8080 |
| accessToken | Current JWT access token |
| refreshToken | Current refresh token |
| knowledgeItemId | ID of an owned knowledge item |

Actual authentication tokens must not be committed to the repository or included in publicly shared Postman environments.

### Recommended Testing Sequence

1. Verify application health.
2. Register a user or log in.
3. Store the returned access and refresh tokens.
4. Retrieve the current user profile.
5. Create a knowledge item.
6. Retrieve the knowledge library.
7. Capture a webpage.
8. Perform semantic search.
9. Ask a context-aware question.
10. Update an owned knowledge item.
11. Delete an owned knowledge item.
12. Refresh authentication tokens.
13. Log out.

### Protected Request Example

**Method:** GET

**URL:**

```text
{{baseUrl}}/api/v1/knowledge-items
```

In the Postman Authorization tab, select Bearer Token and enter:

```text
{{accessToken}}
```

### Public Authentication Requests

For registration, login, refresh and logout, select No Auth in Postman.

Refresh and logout requests receive the refresh token through the JSON request body.

Avoid inheriting an expired access token on public authentication requests because an invalid Bearer token can still be rejected by the security filter chain.

## 11. API Security Considerations

- Never send passwords or authentication tokens in URL query parameters.
- Never expose authentication tokens in application logs.
- Use HTTPS in production.
- Replace both authentication tokens after successful refresh.
- Avoid concurrent refresh operations from the same client session.
- Clear locally stored authentication tokens after logout.
- Do not rely on client-supplied user identifiers for authorization.
- Treat externally captured content and generated AI answers as untrusted data.

Additional security details are available in:

- [Authentication Architecture](authentication.md)
- [Security Architecture](security.md)

## 12. Planned API Enhancements

The following APIs and capabilities are planned for future development:

- User-managed AI provider credentials through BYOK.
- Collection and tag management.
- PDF and document ingestion.
- Knowledge pagination and filtering.
- Bookmark import.
- Browser extension integration.
- Background processing and retry operations.
- Rate limiting and quota management.
- Account recovery and email verification.

These features are not part of the currently implemented API contract.