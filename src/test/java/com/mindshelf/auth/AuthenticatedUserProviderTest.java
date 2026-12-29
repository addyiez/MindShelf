package com.mindshelf.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies authenticated user identity extraction from the security context.
class AuthenticatedUserProviderTest {

    private static final Long USER_ID = 1L;

    private static final Long OTHER_USER_ID = 2L;

    private static final String AUTHENTICATION_REQUIRED_MESSAGE =
            "Authentication is required";

    private static final String INVALID_IDENTITY_MESSAGE =
            "Invalid authenticated user identity";

    private static final Instant ISSUED_AT =
            Instant.parse("2026-01-01T10:00:00Z");

    private static final Instant EXPIRES_AT =
            ISSUED_AT.plusSeconds(900);

    private AuthenticatedUserProvider authenticatedUserProvider;

    // Initializes the provider with an empty security context.
    @BeforeEach
    void setUp() {

        SecurityContextHolder.clearContext();

        authenticatedUserProvider =
                new AuthenticatedUserProvider();
    }

    // Clears authentication to prevent leakage between tests.
    @AfterEach
    void tearDown() {

        SecurityContextHolder.clearContext();
    }

    // Verifies that a valid authenticated JWT returns its user ID.
    @Test
    void shouldReturnAuthenticatedUserId() {

        authenticateUser(USER_ID.toString());

        Long result =
                authenticatedUserProvider.getCurrentUserId();

        assertEquals(USER_ID, result);
    }

    // Verifies that different authenticated users return different identities.
    @Test
    void shouldReturnDifferentAuthenticatedUserIds() {

        authenticateUser(USER_ID.toString());

        assertEquals(
                USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );

        authenticateUser(OTHER_USER_ID.toString());

        assertEquals(
                OTHER_USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );
    }

    // Verifies that the provider accepts the maximum supported user ID.
    @Test
    void shouldAcceptMaximumValidUserId() {

        authenticateUser(
                Long.toString(Long.MAX_VALUE)
        );

        assertEquals(
                Long.valueOf(Long.MAX_VALUE),
                authenticatedUserProvider.getCurrentUserId()
        );
    }

    // Verifies that administrator authentication returns the JWT subject.
    @Test
    void shouldReturnAuthenticatedAdminUserId() {

        Jwt jwt = createJwt(
                USER_ID.toString(),
                UserRole.ADMIN
        );

        JwtAuthenticationToken authentication =
                new JwtAuthenticationToken(
                        jwt,
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_ADMIN"
                                )
                        )
                );

        setAuthentication(authentication);

        assertEquals(
                USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );
    }

    // Verifies that the JWT subject determines the authenticated identity.
    @Test
    void shouldUseJwtSubjectInsteadOfAuthenticationName() {

        Jwt jwt = createJwt(
                USER_ID.toString(),
                UserRole.USER
        );

        JwtAuthenticationToken authentication =
                new JwtAuthenticationToken(
                        jwt,
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_USER"
                                )
                        ),
                        OTHER_USER_ID.toString()
                );

        setAuthentication(authentication);

        assertEquals(
                USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );
    }

    // Verifies that missing authentication is rejected.
    @Test
    void shouldRejectMissingAuthentication() {

        assertAuthenticationRequired();
    }

    // Verifies that unauthenticated JWT principals are rejected.
    @Test
    void shouldRejectUnauthenticatedJwt() {

        Authentication authentication =
                mock(Authentication.class);

        when(authentication.isAuthenticated())
                .thenReturn(false);

        setAuthentication(authentication);

        assertAuthenticationRequired();

        verify(authentication, never())
                .getPrincipal();
    }

    // Verifies that anonymous authentication cannot provide a user identity.
    @Test
    void shouldRejectAnonymousAuthentication() {

        AnonymousAuthenticationToken authentication =
                new AnonymousAuthenticationToken(
                        "test-anonymous-key",
                        "anonymousUser",
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_ANONYMOUS"
                                )
                        )
                );

        setAuthentication(authentication);

        assertAuthenticationRequired();
    }

    // Verifies that authenticated username principals are rejected.
    @Test
    void shouldRejectNonJwtPrincipal() {

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(
                        USER_ID.toString(),
                        null,
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_USER"
                                )
                        )
                );

        setAuthentication(authentication);

        assertAuthenticationRequired();
    }

    // Verifies that authentication without a principal is rejected.
    @Test
    void shouldRejectNullPrincipal() {

        Authentication authentication =
                mock(Authentication.class);

        when(authentication.isAuthenticated())
                .thenReturn(true);

        when(authentication.getPrincipal())
                .thenReturn(null);

        setAuthentication(authentication);

        assertAuthenticationRequired();
    }

    // Verifies that missing, malformed and non-positive JWT subjects are rejected.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ",
            "   ",
            "invalid-user",
            "1.5",
            "0",
            "-1",
            "-100",
            " 1",
            "1 ",
            "9223372036854775808",
            "-9223372036854775809"
    })
    void shouldRejectInvalidJwtSubject(String subject) {

        Jwt jwt = mock(Jwt.class);

        when(jwt.getSubject())
                .thenReturn(subject);

        Authentication authentication =
                mock(Authentication.class);

        when(authentication.isAuthenticated())
                .thenReturn(true);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        setAuthentication(authentication);

        assertInvalidIdentity();
    }

    // Verifies that clearing the context removes the authenticated identity.
    @Test
    void shouldRejectAuthenticationAfterContextIsCleared() {

        authenticateUser(USER_ID.toString());

        assertEquals(
                USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );

        SecurityContextHolder.clearContext();

        assertAuthenticationRequired();
    }

    // Verifies that replacing authentication updates the current user identity.
    @Test
    void shouldNotCachePreviouslyAuthenticatedUserId() {

        authenticateUser(USER_ID.toString());

        Long firstUserId =
                authenticatedUserProvider.getCurrentUserId();

        authenticateUser(OTHER_USER_ID.toString());

        Long secondUserId =
                authenticatedUserProvider.getCurrentUserId();

        assertEquals(USER_ID, firstUserId);
        assertEquals(OTHER_USER_ID, secondUserId);

        assertNotEquals(firstUserId, secondUserId);
    }

    // Verifies that an invalid replacement identity cannot reuse a previous user ID.
    @Test
    void shouldRejectInvalidIdentityAfterValidAuthentication() {

        authenticateUser(USER_ID.toString());

        assertEquals(
                USER_ID,
                authenticatedUserProvider.getCurrentUserId()
        );

        authenticateUser("invalid-user");

        assertInvalidIdentity();
    }

    // Creates a JWT containing the supplied subject and role.
    private Jwt createJwt(
            String subject,
            UserRole role) {

        return Jwt.withTokenValue("test-access-token")
                .header("alg", "HS256")
                .subject(subject)
                .issuedAt(ISSUED_AT)
                .expiresAt(EXPIRES_AT)
                .claim("role", role.name())
                .build();
    }

    // Creates an authenticated JWT security context for a user.
    private void authenticateUser(String subject) {

        Jwt jwt = createJwt(
                subject,
                UserRole.USER
        );

        JwtAuthenticationToken authentication =
                new JwtAuthenticationToken(
                        jwt,
                        List.of(
                                new SimpleGrantedAuthority(
                                        "ROLE_USER"
                                )
                        )
                );

        setAuthentication(authentication);
    }

    // Stores authentication in a fresh security context.
    private void setAuthentication(
            Authentication authentication) {

        SecurityContext context =
                SecurityContextHolder.createEmptyContext();

        context.setAuthentication(authentication);

        SecurityContextHolder.setContext(context);
    }

    // Verifies the exception returned when authentication is unavailable.
    private void assertAuthenticationRequired() {

        AuthenticationCredentialsNotFoundException exception =
                assertThrows(
                        AuthenticationCredentialsNotFoundException.class,
                        authenticatedUserProvider::getCurrentUserId
                );

        assertEquals(
                AUTHENTICATION_REQUIRED_MESSAGE,
                exception.getMessage()
        );
    }

    // Verifies the exception returned for an invalid authenticated identity.
    private void assertInvalidIdentity() {

        AuthenticationCredentialsNotFoundException exception =
                assertThrows(
                        AuthenticationCredentialsNotFoundException.class,
                        authenticatedUserProvider::getCurrentUserId
                );

        assertEquals(
                INVALID_IDENTITY_MESSAGE,
                exception.getMessage()
        );
    }
}