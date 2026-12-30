# Authentication Architecture

## 1. Overview

MindShelf implements stateless JWT-based authentication using Spring Security to protect user accounts, personal knowledge and AI-powered operations.

Each authenticated user has an independent knowledge library. User identity is derived from a validated access token rather than client-supplied user identifiers.

## 2. Technology Stack

| Technology | Purpose |
|---|---|
| Spring Security | Authentication and authorization |
| OAuth2 Resource Server | JWT validation |
| JWT (HS256) | Stateless access tokens |
| Argon2id | Password hashing |
| SecureRandom | Refresh token generation |
| SHA-256 | Refresh token hashing |
| PostgreSQL | User and refresh token persistence |
| Jakarta Validation | Request validation |

## 3. Authentication Components

| Component | Responsibility |
|---|---|
| AuthController | Exposes authentication endpoints |
| AuthService | Handles registration, login and token lifecycle operations |
| JwtService | Generates signed JWT access tokens |
| JwtConfig | Configures JWT encoding and decoding |
| JwtClaimsValidator | Validates required JWT claims |
| RefreshTokenService | Manages refresh token issuance, rotation and revocation |
| SecurityConfig | Defines authentication and authorization rules |
| PasswordEncoderConfig | Configures Argon2 password hashing |
| AuthenticatedUserProvider | Extracts the authenticated user identity |
| SecurityErrorHandler | Returns standardized security error responses |

## 4. Authentication Endpoints

| Method | Endpoint | Authentication |
|---|---|---|
| POST | /api/v1/auth/register | Public |
| POST | /api/v1/auth/login | Public |
| POST | /api/v1/auth/refresh | Refresh token |
| POST | /api/v1/auth/logout | Refresh token |
| GET | /api/v1/auth/me | Access token |

## 5. User Registration

The registration process follows these steps:

1. Validate the registration request.
2. Normalize the email address.
3. Check whether the email address already exists.
4. Hash the password using Argon2id.
5. Persist the user with the default USER role.
6. Generate a signed JWT access token.
7. Generate and persist a hashed refresh token.
8. Return the authentication response.

Database-level uniqueness constraints prevent duplicate accounts, including concurrent registration attempts.

Plaintext passwords are never persisted.

## 6. User Login

The login process validates the supplied credentials against the stored password hash.

Successful authentication creates a new refresh token session and returns an access token.

Invalid credentials return a generic authentication error without explicitly revealing whether an account exists.

A dummy password hash is used when an account does not exist to reduce account enumeration through timing differences.

## 7. Access Token Architecture

MindShelf uses signed JWT access tokens for stateless authentication.

| Property | Configuration |
|---|---|
| Signing algorithm | HS256 |
| Default lifetime | 900 seconds (15 minutes) |
| Issuer | mindshelf |
| Audience | mindshelf-api |
| Signing secret | Environment variable |

### JWT Claims

| Claim | Purpose |
|---|---|
| sub | Authenticated user ID |
| iss | Token issuer |
| aud | Intended token audience |
| iat | Token issuance time |
| exp | Token expiration time |
| jti | Unique token identifier |
| role | User authorization role |

Incoming access tokens are validated for their signature, expiration, issuer, audience and required application-specific claims.

Protected endpoints require the following HTTP header:

`Authorization: Bearer <access-token>`

The signing secret is supplied through the JWT_SECRET environment variable and must not be committed to source control.

## 8. Refresh Token Architecture

Refresh tokens allow users to obtain new access tokens without repeatedly entering their credentials.

| Property | Configuration |
|---|---|
| Token generation | Cryptographically secure random bytes |
| Random token size | 32 bytes |
| Encoding | Base64 URL-safe without padding |
| Storage | SHA-256 token hash |
| Default lifetime | 7 days |
| Rotation | Enabled |
| Reuse detection | Enabled |
| Session grouping | Token family |

Only the hash of a refresh token is persisted in PostgreSQL.

The original refresh token is returned to the client during issuance.

### Refresh Token Rotation

When a valid refresh token is submitted:

1. Locate the stored token using its SHA-256 hash.
2. Acquire the required database locks.
3. Validate the token state and expiration.
4. Revoke the existing refresh token.
5. Generate a replacement refresh token within the same token family.
6. Generate a new access token.
7. Return the updated authentication response.

Rotation preserves the original token family's expiration deadline rather than extending the session indefinitely.

### Refresh Token Reuse Detection

If an already revoked refresh token is submitted again, MindShelf treats the request as potential token reuse.

The associated token family is revoked to prevent further refresh operations using that session.

The client must authenticate again to establish a new session.

### Concurrent Refresh Requests

Database-level pessimistic locking and transactional token lifecycle operations protect against concurrent refresh requests attempting to reuse the same token.

Independent token families support separate login sessions.

## 9. Logout

Logout revokes the refresh token family associated with the submitted refresh token.

The operation is idempotent, allowing repeated logout requests without creating additional token state changes.

Previously issued access tokens remain valid until their expiration because access tokens are stateless and are not currently maintained in a revocation list.

Clients must remove their locally stored authentication tokens after logout.

## 10. Authorization

MindShelf supports two user roles:

| Role | Purpose |
|---|---|
| USER | Standard application access |
| ADMIN | Access to designated administrative endpoints |

Public authentication and health endpoints are explicitly permitted.

Application endpoints under /api/v1 require authentication unless explicitly configured otherwise.

Administrative endpoints require the ADMIN role.

Unmatched endpoints are denied by default.

Administrative privileges do not automatically bypass knowledge ownership restrictions.

## 11. User Identity and Knowledge Isolation

AuthenticatedUserProvider extracts the user ID from the validated JWT subject.

The authenticated identity is propagated through the application service layer.

Ownership is enforced across:

- Knowledge item creation, retrieval, update and deletion.
- Webpage capture.
- Vector indexing and deletion.
- Semantic search.
- Retrieval-augmented generation.
- AI prompt construction and source selection.

Client-supplied user identifiers are not used to establish ownership.

Semantic retrieval applies user-specific vector metadata filtering and validates ownership against relational database records before returning knowledge.

RAG generation receives only the context selected by the user-scoped retrieval pipeline.

## 12. Error Handling

| HTTP Status | Scenario |
|---|---|
| 400 Bad Request | Invalid authentication request |
| 401 Unauthorized | Invalid credentials, missing authentication or invalid token |
| 403 Forbidden | Insufficient permissions |
| 404 Not Found | Knowledge item missing or inaccessible to the authenticated user |
| 409 Conflict | Duplicate email address |

Authentication responses and security errors use cache-control protections to reduce unintended caching of sensitive information.

## 13. Configuration

Authentication configuration is externalized through application properties and environment variables.

```properties
mindshelf.jwt.secret=${JWT_SECRET}
mindshelf.jwt.issuer=mindshelf
mindshelf.jwt.audience=mindshelf-api
mindshelf.jwt.access-token-expiration=900
mindshelf.jwt.refresh-token-expiration=604800
```

Token expiration values are expressed in seconds.

The JWT signing secret must contain at least 32 bytes of decoded key material.

Production secrets must be managed outside the source repository.

## 14. Automated Testing

Authentication and authorization are covered through unit, repository, controller and integration tests.

Test scenarios include:

- User registration and login.
- Password hashing and verification.
- JWT generation and claim validation.
- Invalid and tampered access tokens.
- Refresh token rotation and reuse detection.
- Token expiration and revocation.
- Concurrent registration and refresh operations.
- Knowledge ownership enforcement.
- Cross-user webpage capture isolation.
- Semantic search isolation.
- RAG prompt and source isolation.

### Verified Backend Regression Results

| Metric | Result |
|---|---:|
| Total tests | 753 |
| Passed | 753 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Build status | SUCCESS |

AI providers are mocked during automated testing to avoid external API calls and quota consumption.

## 15. Future Security Enhancements

The current implementation provides the authentication foundation for MindShelf.

Additional production security work includes:

- Authentication rate limiting and abuse prevention.
- Email verification.
- Password reset and account recovery.
- Compromised password screening.
- Secure browser and extension token storage.
- HTTPS enforcement during deployment.
- Refresh token cleanup.
- Signing key rotation.
- Security monitoring and audit logging.
- Encrypted storage of user-provided AI API keys.

These enhancements are tracked separately from the completed authentication implementation.