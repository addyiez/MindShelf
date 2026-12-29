package com.mindshelf.auth.config;

import com.mindshelf.auth.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static org.junit.jupiter.api.Assertions.*;

// Verifies application-specific JWT claim validation.
class JwtClaimsValidatorTest {

    private static final String AUDIENCE = "mindshelf-api-test";

    private static final String ISSUER = "mindshelf-test";

    private static final String USER_ID = "1";

    private static final String JWT_ID = "test-jwt-id";

    private static final Instant ISSUED_AT =
            Instant.parse("2026-01-01T10:00:00Z");

    private static final Instant EXPIRES_AT =
            ISSUED_AT.plusSeconds(900);

    private JwtClaimsValidator jwtClaimsValidator;

    // Initializes the validator with the expected audience.
    @BeforeEach
    void setUp() {

        jwtClaimsValidator =
                new JwtClaimsValidator(AUDIENCE);
    }

    // Verifies that a token with valid user claims is accepted.
    @Test
    void shouldAcceptValidUserToken() {

        Jwt jwt = createValidJwtBuilder().build();

        assertValid(jwt);
    }

    // Verifies that a token with a valid administrator role is accepted.
    @Test
    void shouldAcceptValidAdminToken() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", UserRole.ADMIN.name())
                .build();

        assertValid(jwt);
    }

    // Verifies that multiple audiences are allowed when the expected one exists.
    @Test
    void shouldAcceptTokenContainingExpectedAudience() {

        Jwt jwt = createValidJwtBuilder()
                .audience(List.of(
                        "another-api",
                        AUDIENCE
                ))
                .build();

        assertValid(jwt);
    }

    // Verifies that a token without an audience is rejected.
    @Test
    void shouldRejectMissingAudience() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("aud"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that an empty audience list is rejected.
    @Test
    void shouldRejectEmptyAudience() {

        Jwt jwt = createValidJwtBuilder()
                .audience(List.of())
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a token intended for another application is rejected.
    @Test
    void shouldRejectUnexpectedAudience() {

        Jwt jwt = createValidJwtBuilder()
                .audience(List.of("another-api"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a token without an issued-at timestamp is rejected.
    @Test
    void shouldRejectMissingIssuedAt() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("iat"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a token without an expiration timestamp is rejected.
    @Test
    void shouldRejectMissingExpiration() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("exp"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that identical creation and expiration timestamps are rejected.
    @Test
    void shouldRejectExpirationEqualToIssuedAt() {

        Jwt jwt = mock(Jwt.class);

        when(jwt.getAudience())
                .thenReturn(List.of(AUDIENCE));

        when(jwt.getIssuedAt())
                .thenReturn(ISSUED_AT);

        when(jwt.getExpiresAt())
                .thenReturn(ISSUED_AT);

        assertInvalid(jwt);
    }

    // Verifies that expiration before token creation is rejected.
    @Test
    void shouldRejectExpirationBeforeIssuedAt() {

        Jwt jwt = org.mockito.Mockito.mock(Jwt.class);

        org.mockito.Mockito.when(jwt.getAudience())
                .thenReturn(List.of(AUDIENCE));

        org.mockito.Mockito.when(jwt.getIssuedAt())
                .thenReturn(ISSUED_AT);

        org.mockito.Mockito.when(jwt.getExpiresAt())
                .thenReturn(ISSUED_AT.minusSeconds(1));

        assertInvalid(jwt);
    }

    // Verifies that a token without a user identity is rejected.
    @Test
    void shouldRejectMissingSubject() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("sub"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that an empty user identity is rejected.
    @Test
    void shouldRejectEmptySubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a whitespace-only user identity is rejected.
    @Test
    void shouldRejectBlankSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("   ")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a nonnumeric user identity is rejected.
    @Test
    void shouldRejectNonNumericSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("invalid-user")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a decimal user identity is rejected.
    @Test
    void shouldRejectDecimalSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("1.5")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a zero user identity is rejected.
    @Test
    void shouldRejectZeroSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("0")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a negative user identity is rejected.
    @Test
    void shouldRejectNegativeSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("-1")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a user identity exceeding the Long range is rejected.
    @Test
    void shouldRejectOverflowingSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject("9223372036854775808")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that the maximum positive Long identity is accepted.
    @Test
    void shouldAcceptMaximumLongSubject() {

        Jwt jwt = createValidJwtBuilder()
                .subject(Long.toString(Long.MAX_VALUE))
                .build();

        assertValid(jwt);
    }

    // Verifies that a token without a JWT identifier is rejected.
    @Test
    void shouldRejectMissingJwtId() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("jti"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that an empty JWT identifier is rejected.
    @Test
    void shouldRejectEmptyJwtId() {

        Jwt jwt = createValidJwtBuilder()
                .jti("")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a whitespace-only JWT identifier is rejected.
    @Test
    void shouldRejectBlankJwtId() {

        Jwt jwt = createValidJwtBuilder()
                .jti("   ")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a token without a role is rejected.
    @Test
    void shouldRejectMissingRole() {

        Jwt jwt = createValidJwtBuilder()
                .claims(claims -> claims.remove("role"))
                .build();

        assertInvalid(jwt);
    }

    // Verifies that an empty role is rejected.
    @Test
    void shouldRejectEmptyRole() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", "")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that a whitespace-only role is rejected.
    @Test
    void shouldRejectBlankRole() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", "   ")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that an unsupported role is rejected.
    @Test
    void shouldRejectUnsupportedRole() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", "SUPER_ADMIN")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that role validation is case-sensitive.
    @Test
    void shouldRejectLowercaseRole() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", "user")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that roles with unexpected whitespace are rejected.
    @Test
    void shouldRejectRoleWithWhitespace() {

        Jwt jwt = createValidJwtBuilder()
                .claim("role", " USER ")
                .build();

        assertInvalid(jwt);
    }

    // Verifies that invalid claims return a generic validation error.
    @Test
    void shouldReturnGenericInvalidTokenError() {

        Jwt jwt = createValidJwtBuilder()
                .subject("invalid-user")
                .build();

        OAuth2TokenValidatorResult result =
                jwtClaimsValidator.validate(jwt);

        assertTrue(result.hasErrors());
        assertEquals(1, result.getErrors().size());

        OAuth2Error error = result.getErrors()
                .iterator()
                .next();

        assertEquals(
                "invalid_token",
                error.getErrorCode()
        );

        assertEquals(
                "Invalid access token claims",
                error.getDescription()
        );
    }

    // Creates a JWT builder containing valid application-specific claims.
    private Jwt.Builder createValidJwtBuilder() {

        return Jwt.withTokenValue("test-access-token")
                .header("alg", "HS256")
                .issuer(ISSUER)
                .audience(List.of(AUDIENCE))
                .subject(USER_ID)
                .issuedAt(ISSUED_AT)
                .expiresAt(EXPIRES_AT)
                .jti(JWT_ID)
                .claim("role", UserRole.USER.name());
    }

    // Verifies that application-specific claim validation succeeds.
    private void assertValid(Jwt jwt) {

        OAuth2TokenValidatorResult result =
                jwtClaimsValidator.validate(jwt);

        assertFalse(result.hasErrors());
        assertTrue(result.getErrors().isEmpty());
    }

    // Verifies that invalid claims produce the expected error code.
    private void assertInvalid(Jwt jwt) {

        OAuth2TokenValidatorResult result =
                jwtClaimsValidator.validate(jwt);

        assertTrue(result.hasErrors());

        assertTrue(
                result.getErrors()
                        .stream()
                        .anyMatch(error ->
                                "invalid_token".equals(
                                        error.getErrorCode()
                                )
                        )
        );
    }
}