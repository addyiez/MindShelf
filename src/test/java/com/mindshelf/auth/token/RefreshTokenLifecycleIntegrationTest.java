package com.mindshelf.auth.token;

import com.mindshelf.auth.AuthService;
import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.LoginRequestDto;
import com.mindshelf.auth.dto.RefreshTokenRequestDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.support.MockAiServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Verifies refresh token lifecycle and committed database changes.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
class RefreshTokenLifecycleIntegrationTest {

    private static final String USER_NAME =
            "MindShelf Lifecycle User";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String INVALID_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    private static final long REFRESH_TOKEN_EXPIRATION =
            604800L;

    @Autowired
    private AuthService authService;

    @Autowired
    private RefreshTokenService refreshTokenService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> testEmails = new ArrayList<>();

    private String email;

    private Long userId;

    private AuthResponseDto registration;

    // Creates an independent account for each lifecycle test.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();

        email = generateEmail();

        registration = registerUser(email);

        userId = registration.user().id();
    }

    // Removes only accounts and tokens created by the current test.
    @AfterEach
    void tearDown() {

        assertTestDatabase();

        for (String testEmail : testEmails) {

            jdbcTemplate.update("""
                    DELETE FROM refresh_tokens
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, testEmail);

            jdbcTemplate.update("""
                    DELETE FROM users
                    WHERE email = ?
                    """, testEmail);
        }

        testEmails.clear();
    }

    // Verifies that registration creates an active refresh token.
    @Test
    void shouldCreateActiveRefreshToken() {

        TokenState token = findToken(
                registration.refreshToken()
        );

        assertEquals(userId, token.userId());
        assertNotNull(token.familyId());
        assertNotNull(token.createdAt());
        assertNull(token.revokedAt());

        assertTrue(token.expiresAt().isAfter(Instant.now()));

        assertTrue(token.isActive());

        assertEquals(1L, countUserTokens(userId));
        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that only the refresh token hash is stored.
    @Test
    void shouldPersistOnlyRefreshTokenHash() {

        String rawToken = registration.refreshToken();

        TokenState token = findToken(rawToken);

        assertEquals(
                calculateHash(rawToken),
                token.tokenHash()
        );

        assertNotEquals(rawToken, token.tokenHash());

        assertEquals(64, token.tokenHash().length());

        assertEquals(0L, countTokensByHash(rawToken));
    }

    // Verifies that new sessions receive the configured expiration.
    @Test
    void shouldAssignConfiguredSessionExpiration() {

        TokenState token = findToken(
                registration.refreshToken()
        );

        long lifetime = token.expiresAt().getEpochSecond()
                - token.createdAt().getEpochSecond();

        assertTrue(
                lifetime >= REFRESH_TOKEN_EXPIRATION - 5
                        && lifetime <= REFRESH_TOKEN_EXPIRATION,
                "Refresh token lifetime must match the configuration"
        );
    }

    // Verifies that refresh token rotation revokes the original token.
    @Test
    void shouldRevokeOriginalTokenDuringRotation() {

        String originalToken = registration.refreshToken();

        AuthResponseDto refreshed = refresh(originalToken);

        TokenState original = findToken(originalToken);

        TokenState replacement = findToken(
                refreshed.refreshToken()
        );

        assertNotNull(original.revokedAt());

        assertFalse(original.isActive());

        assertTrue(replacement.isActive());

        assertEquals(2L, countUserTokens(userId));
        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that rotation generates a different refresh token.
    @Test
    void shouldGenerateDifferentTokenDuringRotation() {

        AuthResponseDto refreshed = refresh(
                registration.refreshToken()
        );

        assertNotEquals(
                registration.refreshToken(),
                refreshed.refreshToken()
        );

        assertNotEquals(
                registration.accessToken(),
                refreshed.accessToken()
        );
    }

    // Verifies that rotation preserves the original session family.
    @Test
    void shouldPreserveTokenFamilyDuringRotation() {

        TokenState original = findToken(
                registration.refreshToken()
        );

        AuthResponseDto refreshed = refresh(
                registration.refreshToken()
        );

        TokenState replacement = findToken(
                refreshed.refreshToken()
        );

        assertEquals(
                original.familyId(),
                replacement.familyId()
        );

        assertEquals(
                original.userId(),
                replacement.userId()
        );

        assertEquals(
                2L,
                countFamilyTokens(original.familyId())
        );
    }

    // Verifies that rotation does not extend the session expiration.
    @Test
    void shouldPreserveOriginalSessionExpiration() {

        TokenState original = findToken(
                registration.refreshToken()
        );

        AuthResponseDto refreshed = refresh(
                registration.refreshToken()
        );

        TokenState replacement = findToken(
                refreshed.refreshToken()
        );

        assertEquals(
                original.expiresAt(),
                replacement.expiresAt()
        );

        assertEquals(
                original.expiresAt(),
                refreshed.refreshTokenExpiresAt()
        );
    }

    // Verifies that repeated rotations maintain one active token.
    @Test
    void shouldSupportMultipleSequentialRotations() {

        String firstToken = registration.refreshToken();

        String secondToken = refresh(firstToken)
                .refreshToken();

        String thirdToken = refresh(secondToken)
                .refreshToken();

        String fourthToken = refresh(thirdToken)
                .refreshToken();

        assertFalse(findToken(firstToken).isActive());

        assertFalse(findToken(secondToken).isActive());

        assertFalse(findToken(thirdToken).isActive());

        assertTrue(findToken(fourthToken).isActive());

        assertEquals(4L, countUserTokens(userId));
        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that repeated rotations preserve the same family and expiration.
    @Test
    void shouldPreserveSessionDetailsAcrossMultipleRotations() {

        TokenState original = findToken(
                registration.refreshToken()
        );

        String currentToken = registration.refreshToken();

        for (int index = 0; index < 3; index++) {

            currentToken = refresh(currentToken)
                    .refreshToken();

            TokenState replacement = findToken(currentToken);

            assertEquals(
                    original.familyId(),
                    replacement.familyId()
            );

            assertEquals(
                    original.expiresAt(),
                    replacement.expiresAt()
            );

            assertEquals(
                    original.userId(),
                    replacement.userId()
            );
        }
    }

    // Verifies that a previously rotated token cannot be reused.
    @Test
    void shouldRejectReuseOfRotatedToken() {

        String originalToken = registration.refreshToken();

        refresh(originalToken);

        assertInvalidRefresh(originalToken);

        assertEquals(2L, countUserTokens(userId));
    }

    // Verifies that token reuse permanently revokes the replacement token.
    @Test
    void shouldCommitFamilyRevocationAfterReuseException() {

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        UUID familyId = findToken(originalToken)
                .familyId();

        assertTrue(findToken(replacementToken).isActive());

        assertInvalidRefresh(originalToken);

        TokenState replacement = findToken(replacementToken);

        assertNotNull(replacement.revokedAt());

        assertFalse(replacement.isActive());

        assertEquals(0L, countNonRevokedFamilyTokens(familyId));

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(2L, countFamilyTokens(familyId));
    }

    // Verifies that reusing the oldest token revokes the latest descendant.
    @Test
    void shouldRevokeLatestDescendantWhenOldestTokenIsReused() {

        String firstToken = registration.refreshToken();

        String secondToken = refresh(firstToken)
                .refreshToken();

        String thirdToken = refresh(secondToken)
                .refreshToken();

        String fourthToken = refresh(thirdToken)
                .refreshToken();

        UUID familyId = findToken(firstToken)
                .familyId();

        assertInvalidRefresh(firstToken);

        assertFalse(findToken(firstToken).isActive());

        assertFalse(findToken(secondToken).isActive());

        assertFalse(findToken(thirdToken).isActive());

        assertFalse(findToken(fourthToken).isActive());

        assertEquals(0L, countNonRevokedFamilyTokens(familyId));

        assertEquals(4L, countFamilyTokens(familyId));
    }

    // Verifies that a replacement token cannot be refreshed after reuse detection.
    @Test
    void shouldRejectReplacementAfterFamilyRevocation() {

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        assertInvalidRefresh(originalToken);

        assertInvalidRefresh(replacementToken);

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(2L, countUserTokens(userId));
    }

    // Verifies that independent logins create different session families.
    @Test
    void shouldCreateIndependentSessionFamilies() {

        AuthResponseDto login = loginUser(email);

        TokenState registrationToken = findToken(
                registration.refreshToken()
        );

        TokenState loginToken = findToken(
                login.refreshToken()
        );

        assertNotEquals(
                registrationToken.familyId(),
                loginToken.familyId()
        );

        assertEquals(
                registrationToken.userId(),
                loginToken.userId()
        );

        assertTrue(registrationToken.isActive());

        assertTrue(loginToken.isActive());

        assertEquals(2L, countActiveUserTokens(userId));
    }

    // Verifies that reuse detection does not revoke unrelated session families.
    @Test
    void shouldPreserveIndependentSessionDuringReuseDetection() {

        String originalToken = registration.refreshToken();

        String independentToken = loginUser(email)
                .refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        assertInvalidRefresh(originalToken);

        assertFalse(findToken(replacementToken).isActive());

        assertTrue(findToken(independentToken).isActive());

        assertEquals(1L, countActiveUserTokens(userId));

        String rotatedIndependentToken = refresh(independentToken)
                .refreshToken();

        assertTrue(
                findToken(rotatedIndependentToken).isActive()
        );

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that reuse detection does not affect another user's sessions.
    @Test
    void shouldPreserveOtherUserSessionsDuringReuseDetection() {

        AuthResponseDto otherRegistration =
                registerUser(generateEmail());

        String otherToken = otherRegistration.refreshToken();

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        assertInvalidRefresh(originalToken);

        assertFalse(findToken(replacementToken).isActive());

        assertTrue(findToken(otherToken).isActive());

        assertEquals(0L, countActiveUserTokens(userId));

        assertEquals(
                1L,
                countActiveUserTokens(
                        otherRegistration.user().id()
                )
        );
    }

    // Verifies that expired refresh tokens cannot be rotated.
    @Test
    void shouldRejectExpiredRefreshToken() {

        String rawToken = registration.refreshToken();

        expireToken(rawToken);

        assertInvalidRefresh(rawToken);

        TokenState token = findToken(rawToken);

        assertFalse(token.isActive());

        assertNull(token.revokedAt());

        assertEquals(1L, countUserTokens(userId));
        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that an expired session does not affect independent sessions.
    @Test
    void shouldPreserveOtherSessionsWhenTokenExpires() {

        String originalToken = registration.refreshToken();

        String independentToken = loginUser(email)
                .refreshToken();

        expireToken(originalToken);

        assertInvalidRefresh(originalToken);

        assertTrue(findToken(independentToken).isActive());

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that revoked token reuse is detected even after expiration.
    @Test
    void shouldDetectReuseOfExpiredRevokedToken() {

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        expireToken(originalToken);

        assertInvalidRefresh(originalToken);

        assertFalse(findToken(replacementToken).isActive());

        assertNotNull(
                findToken(replacementToken).revokedAt()
        );

        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that unknown refresh tokens do not affect existing sessions.
    @Test
    void shouldRejectUnknownRefreshToken() {

        String unknownToken = "z".repeat(43);

        assertEquals(
                0L,
                countTokensByHash(calculateHash(unknownToken))
        );

        assertInvalidRefresh(unknownToken);

        assertTrue(
                findToken(registration.refreshToken()).isActive()
        );

        assertEquals(1L, countUserTokens(userId));
    }

    // Verifies that malformed refresh tokens cannot change database state.
    @Test
    void shouldRejectMalformedRefreshToken() {

        assertInvalidRefresh("invalid-token");

        assertTrue(
                findToken(registration.refreshToken()).isActive()
        );

        assertEquals(1L, countUserTokens(userId));
    }

    // Verifies that logout permanently revokes the active refresh token.
    @Test
    void shouldRevokeTokenDuringLogout() {

        String rawToken = registration.refreshToken();

        logout(rawToken);

        TokenState token = findToken(rawToken);

        assertNotNull(token.revokedAt());

        assertFalse(token.isActive());

        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that logout using the latest token revokes its session family.
    @Test
    void shouldRevokeSessionFamilyDuringLogout() {

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        UUID familyId = findToken(originalToken)
                .familyId();

        logout(replacementToken);

        assertEquals(0L, countNonRevokedFamilyTokens(familyId));

        assertEquals(2L, countFamilyTokens(familyId));
    }

    // Verifies that logout using an older token revokes its active descendant.
    @Test
    void shouldRevokeFamilyWhenLoggingOutWithOldToken() {

        String originalToken = registration.refreshToken();

        String replacementToken = refresh(originalToken)
                .refreshToken();

        logout(originalToken);

        assertFalse(findToken(replacementToken).isActive());

        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that logout does not revoke independent login sessions.
    @Test
    void shouldPreserveIndependentSessionDuringLogout() {

        String independentToken = loginUser(email)
                .refreshToken();

        logout(registration.refreshToken());

        assertFalse(
                findToken(registration.refreshToken()).isActive()
        );

        assertTrue(findToken(independentToken).isActive());

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that repeated logout preserves the original revocation timestamp.
    @Test
    void shouldPreserveRevocationTimestampDuringRepeatedLogout() {

        String rawToken = registration.refreshToken();

        logout(rawToken);

        Instant originalRevocation = findToken(rawToken)
                .revokedAt();

        assertNotNull(originalRevocation);

        logout(rawToken);

        assertEquals(
                originalRevocation,
                findToken(rawToken).revokedAt()
        );

        assertEquals(0L, countActiveUserTokens(userId));
    }

    // Verifies that unknown but correctly formatted logout tokens are harmless.
    @Test
    void shouldAllowLogoutWithUnknownToken() {

        String unknownToken = "z".repeat(43);

        assertEquals(
                0L,
                countTokensByHash(calculateHash(unknownToken))
        );

        assertDoesNotThrow(() -> logout(unknownToken));

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that logout also revokes expired tokens.
    @Test
    void shouldRevokeExpiredTokenDuringLogout() {

        String rawToken = registration.refreshToken();

        expireToken(rawToken);

        logout(rawToken);

        TokenState token = findToken(rawToken);

        assertNotNull(token.revokedAt());

        assertFalse(token.isActive());
    }

    // Verifies that user-wide revocation affects every session family.
    @Test
    void shouldRevokeAllUserSessions() {

        String firstToken = registration.refreshToken();

        String secondToken = loginUser(email)
                .refreshToken();

        String thirdToken = loginUser(email)
                .refreshToken();

        refreshTokenService.revokeAllUserTokens(userId);

        assertFalse(findToken(firstToken).isActive());

        assertFalse(findToken(secondToken).isActive());

        assertFalse(findToken(thirdToken).isActive());

        assertEquals(0L, countNonRevokedUserTokens(userId));

        assertEquals(3L, countUserTokens(userId));
    }

    // Verifies that user-wide revocation does not affect another account.
    @Test
    void shouldPreserveOtherUserSessionsDuringUserWideRevocation() {

        AuthResponseDto otherRegistration =
                registerUser(generateEmail());

        loginUser(email);

        refreshTokenService.revokeAllUserTokens(userId);

        assertEquals(0L, countActiveUserTokens(userId));

        assertTrue(
                findToken(otherRegistration.refreshToken())
                        .isActive()
        );

        assertEquals(
                1L,
                countActiveUserTokens(
                        otherRegistration.user().id()
                )
        );
    }

    // Verifies that user-wide revocation includes expired non-revoked tokens.
    @Test
    void shouldRevokeExpiredSessionsDuringUserWideRevocation() {

        String expiredToken = registration.refreshToken();

        String activeToken = loginUser(email)
                .refreshToken();

        expireToken(expiredToken);

        refreshTokenService.revokeAllUserTokens(userId);

        assertNotNull(findToken(expiredToken).revokedAt());

        assertNotNull(findToken(activeToken).revokedAt());

        assertEquals(0L, countNonRevokedUserTokens(userId));
    }

    // Verifies that repeated user-wide revocation remains idempotent.
    @Test
    void shouldAllowRepeatedUserWideRevocation() {

        String rawToken = registration.refreshToken();

        refreshTokenService.revokeAllUserTokens(userId);

        Instant originalRevocation = findToken(rawToken)
                .revokedAt();

        assertNotNull(originalRevocation);

        refreshTokenService.revokeAllUserTokens(userId);

        assertEquals(
                originalRevocation,
                findToken(rawToken).revokedAt()
        );
    }

    // Verifies that a user can create a new session after all sessions are revoked.
    @Test
    void shouldAllowNewLoginAfterUserWideRevocation() {

        String originalToken = registration.refreshToken();

        refreshTokenService.revokeAllUserTokens(userId);

        String newToken = loginUser(email)
                .refreshToken();

        assertFalse(findToken(originalToken).isActive());

        assertTrue(findToken(newToken).isActive());

        assertNotEquals(
                findToken(originalToken).familyId(),
                findToken(newToken).familyId()
        );

        assertEquals(1L, countActiveUserTokens(userId));
    }

    // Verifies that direct token creation persists a new independent session.
    @Test
    void shouldCreateRefreshTokenForExistingUser() {

        User user = userRepository.findById(userId)
                .orElseThrow();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        TokenState token = findToken(result.token());

        assertEquals(userId, token.userId());

        assertTrue(token.isActive());

        assertNotEquals(
                findToken(registration.refreshToken()).familyId(),
                token.familyId()
        );

        assertEquals(2L, countActiveUserTokens(userId));
    }

    // Generates and tracks a unique test account email.
    private String generateEmail() {

        String testEmail = "token-lifecycle-"
                + UUID.randomUUID()
                + "@example.com";

        testEmails.add(testEmail);

        return testEmail;
    }

    // Registers an account through the real authentication service.
    private AuthResponseDto registerUser(String userEmail) {

        return authService.register(
                new RegisterRequestDto(
                        USER_NAME,
                        userEmail,
                        PASSWORD
                )
        );
    }

    // Creates an independent login session for an existing account.
    private AuthResponseDto loginUser(String userEmail) {

        return authService.login(
                new LoginRequestDto(
                        userEmail,
                        PASSWORD
                )
        );
    }

    // Rotates a token through the real authentication service.
    private AuthResponseDto refresh(String rawToken) {

        return authService.refresh(
                new RefreshTokenRequestDto(rawToken)
        );
    }

    // Revokes a session through the real authentication service.
    private void logout(String rawToken) {

        authService.logout(
                new RefreshTokenRequestDto(rawToken)
        );
    }

    // Verifies that an invalid token produces the expected security exception.
    private void assertInvalidRefresh(String rawToken) {

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refresh(rawToken)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );
    }

    // Reads committed token state directly from PostgreSQL.
    private TokenState findToken(String rawToken) {

        return jdbcTemplate.queryForObject("""
                SELECT user_id,
                       token_hash,
                       family_id,
                       expires_at,
                       revoked_at,
                       created_at
                FROM refresh_tokens
                WHERE token_hash = ?
                """,
                (resultSet, rowNumber) -> {

                    Timestamp revokedAt =
                            resultSet.getTimestamp("revoked_at");

                    return new TokenState(
                            resultSet.getLong("user_id"),
                            resultSet.getString("token_hash"),
                            resultSet.getObject(
                                    "family_id",
                                    UUID.class
                            ),
                            resultSet.getTimestamp(
                                    "expires_at"
                            ).toInstant(),
                            revokedAt == null
                                    ? null
                                    : revokedAt.toInstant(),
                            resultSet.getTimestamp(
                                    "created_at"
                            ).toInstant()
                    );
                },
                calculateHash(rawToken)
        );
    }

    // Simulates expiration without waiting for the session lifetime.
    private void expireToken(String rawToken) {

        int updatedRows = jdbcTemplate.update("""
                UPDATE refresh_tokens
                SET expires_at = ?
                WHERE token_hash = ?
                """,
                Timestamp.from(
                        Instant.now().minusSeconds(3600)
                ),
                calculateHash(rawToken)
        );

        assertEquals(1, updatedRows);
    }

    // Counts all persisted token records belonging to a user.
    private long countUserTokens(Long ownerId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                """, ownerId);
    }

    // Counts active and unexpired tokens belonging to a user.
    private long countActiveUserTokens(Long ownerId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                  AND revoked_at IS NULL
                  AND expires_at > CURRENT_TIMESTAMP
                """, ownerId);
    }

    // Counts non-revoked tokens including expired tokens.
    private long countNonRevokedUserTokens(Long ownerId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE user_id = ?
                  AND revoked_at IS NULL
                """, ownerId);
    }

    // Counts all token records belonging to a session family.
    private long countFamilyTokens(UUID familyId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE family_id = ?
                """, familyId);
    }

    // Counts non-revoked tokens belonging to a session family.
    private long countNonRevokedFamilyTokens(UUID familyId) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE family_id = ?
                  AND revoked_at IS NULL
                """, familyId);
    }

    // Counts persisted records matching a token hash.
    private long countTokensByHash(String tokenHash) {

        return count("""
                SELECT COUNT(*)
                FROM refresh_tokens
                WHERE token_hash = ?
                """, tokenHash);
    }

    // Executes a database count query.
    private long count(String sql, Object... arguments) {

        Long result = jdbcTemplate.queryForObject(
                sql,
                Long.class,
                arguments
        );

        return result == null ? 0L : result;
    }

    // Calculates the SHA-256 hash used for token lookup.
    private String calculateHash(String rawToken) {

        try {

            byte[] hash = MessageDigest
                    .getInstance("SHA-256")
                    .digest(
                            rawToken.getBytes(
                                    StandardCharsets.UTF_8
                            )
                    );

            return HexFormat.of().formatHex(hash);

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to calculate test token hash",
                    exception
            );
        }
    }

    // Prevents test operations against an unintended database.
    private void assertTestDatabase() {

        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(
                TEST_DATABASE,
                database,
                "Lifecycle tests must use mindshelf_test"
        );
    }

    // Represents a snapshot of committed refresh token state.
    private record TokenState(
            Long userId,
            String tokenHash,
            UUID familyId,
            Instant expiresAt,
            Instant revokedAt,
            Instant createdAt
    ) {

        // Checks whether the persisted token remains active.
        boolean isActive() {

            return revokedAt == null
                    && expiresAt.isAfter(Instant.now());
        }
    }
}