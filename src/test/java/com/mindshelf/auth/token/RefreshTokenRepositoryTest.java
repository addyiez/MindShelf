package com.mindshelf.auth.token;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import com.mindshelf.support.MockAiServices;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

// Verifies refresh token persistence, ownership and session queries.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
@Transactional
class RefreshTokenRepositoryTest {

    private static final String TOKEN_HASH = "a".repeat(64);

    private static final String SECOND_TOKEN_HASH = "b".repeat(64);

    private static final String THIRD_TOKEN_HASH = "c".repeat(64);

    private static final String FOURTH_TOKEN_HASH = "d".repeat(64);

    private static final String UNKNOWN_TOKEN_HASH = "e".repeat(64);

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User user;

    private User otherUser;

    private UUID familyId;

    private UUID otherFamilyId;

    private Instant expiresAt;

    // Creates independent users and session families for each test.
    @BeforeEach
    void setUp() {

        user = userRepository.saveAndFlush(
                new User(
                        "MindShelf User",
                        "refresh-user@example.com",
                        "test-password-hash"
                )
        );

        otherUser = userRepository.saveAndFlush(
                new User(
                        "Other User",
                        "refresh-other@example.com",
                        "another-password-hash"
                )
        );

        familyId = UUID.randomUUID();

        otherFamilyId = UUID.randomUUID();

        expiresAt = Instant.now()
                .plusSeconds(604800)
                .truncatedTo(ChronoUnit.MICROS);
    }

    // Verifies that refresh token details are persisted correctly.
    @Test
    void shouldSaveAndRetrieveRefreshToken() {

        RefreshToken savedToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        entityManager.clear();

        RefreshToken result = refreshTokenRepository
                .findById(savedToken.getId())
                .orElseThrow();

        assertNotNull(result.getId());

        assertEquals(savedToken.getId(), result.getId());
        assertEquals(user.getId(), result.getUser().getId());
        assertEquals(TOKEN_HASH, result.getTokenHash());
        assertEquals(familyId, result.getFamilyId());
        assertEquals(expiresAt, result.getExpiresAt());

        assertNotNull(result.getCreatedAt());
        assertNull(result.getRevokedAt());

        assertTrue(result.isActive());
    }

    // Verifies that a token remains associated with its correct owner.
    @Test
    void shouldPreserveTokenOwnership() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                otherUser,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        entityManager.clear();

        RefreshToken firstResult = refreshTokenRepository
                .findById(firstToken.getId())
                .orElseThrow();

        RefreshToken secondResult = refreshTokenRepository
                .findById(secondToken.getId())
                .orElseThrow();

        assertEquals(
                user.getId(),
                firstResult.getUser().getId()
        );

        assertEquals(
                otherUser.getId(),
                secondResult.getUser().getId()
        );

        assertNotEquals(
                firstResult.getUser().getId(),
                secondResult.getUser().getId()
        );
    }

    // Verifies that token creation timestamps are initialized correctly.
    @Test
    void shouldInitializeCreationTimestamp() {

        Instant beforeSave = Instant.now().minusSeconds(1);

        RefreshToken savedToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        entityManager.clear();

        RefreshToken result = refreshTokenRepository
                .findById(savedToken.getId())
                .orElseThrow();

        Instant afterSave = Instant.now().plusSeconds(1);

        assertNotNull(result.getCreatedAt());

        assertFalse(
                result.getCreatedAt().isBefore(beforeSave)
        );

        assertFalse(
                result.getCreatedAt().isAfter(afterSave)
        );
    }

    // Verifies that token hashes cannot be duplicated across users.
    @Test
    void shouldRejectDuplicateTokenHash() {

        createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken duplicateToken = new RefreshToken(
                otherUser,
                TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> refreshTokenRepository.saveAndFlush(
                        duplicateToken
                )
        );
    }

    // Verifies that different token hashes can be stored independently.
    @Test
    void shouldAllowDifferentTokenHashes() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                familyId,
                expiresAt
        );

        entityManager.clear();

        assertNotEquals(
                firstToken.getId(),
                secondToken.getId()
        );

        assertTrue(
                refreshTokenRepository
                        .findById(firstToken.getId())
                        .isPresent()
        );

        assertTrue(
                refreshTokenRepository
                        .findById(secondToken.getId())
                        .isPresent()
        );
    }

    // Verifies that a token hash resolves to its correct user ID.
    @Test
    void shouldFindUserIdByTokenHash() {

        createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        createAndSaveToken(
                otherUser,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        entityManager.clear();

        assertEquals(
                Optional.of(user.getId()),
                refreshTokenRepository
                        .findUserIdByTokenHash(TOKEN_HASH)
        );

        assertEquals(
                Optional.of(otherUser.getId()),
                refreshTokenRepository
                        .findUserIdByTokenHash(SECOND_TOKEN_HASH)
        );
    }

    // Verifies that an unknown token hash returns an empty user lookup.
    @Test
    void shouldReturnEmptyForUnknownTokenHash() {

        Optional<Long> result = refreshTokenRepository
                .findUserIdByTokenHash(UNKNOWN_TOKEN_HASH);

        assertTrue(result.isEmpty());
    }

    // Verifies that revoked tokens retain their user association.
    @Test
    void shouldFindUserIdForRevokedToken() {

        RefreshToken token = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(token);

        entityManager.clear();

        assertEquals(
                Optional.of(user.getId()),
                refreshTokenRepository
                        .findUserIdByTokenHash(TOKEN_HASH)
        );
    }

    // Verifies that expired tokens retain their user association.
    @Test
    void shouldFindUserIdForExpiredToken() {

        createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        entityManager.clear();

        assertEquals(
                Optional.of(user.getId()),
                refreshTokenRepository
                        .findUserIdByTokenHash(TOKEN_HASH)
        );
    }

    // Verifies that a refresh token can be retrieved with a write lock.
    @Test
    void shouldFindTokenByHashForUpdate() {

        RefreshToken savedToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        entityManager.clear();

        RefreshToken lockedToken = refreshTokenRepository
                .findByTokenHashForUpdate(TOKEN_HASH)
                .orElseThrow();

        assertEquals(
                savedToken.getId(),
                lockedToken.getId()
        );

        assertEquals(
                TOKEN_HASH,
                lockedToken.getTokenHash()
        );

        assertEquals(
                LockModeType.PESSIMISTIC_WRITE,
                entityManager.getLockMode(lockedToken)
        );
    }

    // Verifies that locking an unknown token returns an empty result.
    @Test
    void shouldReturnEmptyWhenTokenToLockDoesNotExist() {

        Optional<RefreshToken> result = refreshTokenRepository
                .findByTokenHashForUpdate(UNKNOWN_TOKEN_HASH);

        assertTrue(result.isEmpty());
    }

    // Verifies that revoked tokens remain accessible for reuse detection.
    @Test
    void shouldFindRevokedTokenForUpdate() {

        RefreshToken token = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(token);

        entityManager.clear();

        RefreshToken result = refreshTokenRepository
                .findByTokenHashForUpdate(TOKEN_HASH)
                .orElseThrow();

        assertTrue(result.isRevoked());
        assertFalse(result.isActive());
        assertNotNull(result.getRevokedAt());
    }

    // Verifies that family queries exclude revoked tokens.
    @Test
    void shouldFindOnlyNonRevokedTokensInFamily() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken revokedToken = createAndSaveToken(
                user,
                THIRD_TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(revokedToken);

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        assertEquals(2, result.size());

        assertEquals(
                Set.of(firstToken.getId(), secondToken.getId()),
                extractTokenIds(result)
        );
    }

    // Verifies that family queries exclude independent session families.
    @Test
    void shouldExcludeTokensFromOtherFamilies() {

        RefreshToken expectedToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        createAndSaveToken(
                otherUser,
                THIRD_TOKEN_HASH,
                UUID.randomUUID(),
                expiresAt
        );

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        assertEquals(1, result.size());

        assertEquals(
                Set.of(expectedToken.getId()),
                extractTokenIds(result)
        );
    }

    // Verifies that expired but non-revoked tokens remain in family queries.
    @Test
    void shouldIncludeExpiredNonRevokedTokensInFamily() {

        RefreshToken expiredToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        assertEquals(1, result.size());

        RefreshToken retrievedToken = result.getFirst();

        assertEquals(
                expiredToken.getId(),
                retrievedToken.getId()
        );

        assertTrue(retrievedToken.isExpired());
        assertFalse(retrievedToken.isRevoked());
        assertFalse(retrievedToken.isActive());
    }

    // Verifies that an unknown token family returns an empty list.
    @Test
    void shouldReturnEmptyForUnknownFamily() {

        List<RefreshToken> result = refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(
                        UUID.randomUUID()
                );

        assertTrue(result.isEmpty());
    }

    // Verifies that a fully revoked family has no non-revoked tokens.
    @Test
    void shouldReturnEmptyWhenAllFamilyTokensAreRevoked() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(firstToken);
        revokeAndSaveToken(secondToken);

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        assertTrue(result.isEmpty());
    }

    // Verifies that user queries retrieve non-revoked tokens across families.
    @Test
    void shouldFindNonRevokedTokensAcrossUserFamilies() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        RefreshToken revokedToken = createAndSaveToken(
                user,
                THIRD_TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(revokedToken);

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(user.getId());

        assertEquals(2, result.size());

        assertEquals(
                Set.of(firstToken.getId(), secondToken.getId()),
                extractTokenIds(result)
        );
    }

    // Verifies that user queries exclude tokens belonging to another user.
    @Test
    void shouldExcludeTokensBelongingToOtherUsers() {

        RefreshToken expectedToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken otherToken = createAndSaveToken(
                otherUser,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        entityManager.clear();

        List<RefreshToken> firstResult = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(user.getId());

        List<RefreshToken> secondResult = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(otherUser.getId());

        assertEquals(
                Set.of(expectedToken.getId()),
                extractTokenIds(firstResult)
        );

        assertEquals(
                Set.of(otherToken.getId()),
                extractTokenIds(secondResult)
        );
    }

    // Verifies that user queries include expired but non-revoked tokens.
    @Test
    void shouldIncludeExpiredNonRevokedTokensForUser() {

        RefreshToken expiredToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(user.getId());

        assertEquals(1, result.size());

        assertEquals(
                expiredToken.getId(),
                result.getFirst().getId()
        );

        assertTrue(result.getFirst().isExpired());
        assertFalse(result.getFirst().isActive());
    }

    // Verifies that users without refresh tokens receive an empty list.
    @Test
    void shouldReturnEmptyWhenUserHasNoTokens() {

        createAndSaveToken(
                otherUser,
                TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(user.getId());

        assertTrue(result.isEmpty());
    }

    // Verifies that a user's fully revoked sessions return an empty list.
    @Test
    void shouldReturnEmptyWhenAllUserTokensAreRevoked() {

        RefreshToken firstToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken secondToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        revokeAndSaveToken(firstToken);
        revokeAndSaveToken(secondToken);

        entityManager.clear();

        List<RefreshToken> result = refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(user.getId());

        assertTrue(result.isEmpty());
    }

    // Verifies that revocation timestamps are persisted correctly.
    @Test
    void shouldPersistTokenRevocation() {

        RefreshToken token = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        Instant beforeRevocation = Instant.now().minusSeconds(1);

        revokeAndSaveToken(token);

        entityManager.clear();

        RefreshToken result = refreshTokenRepository
                .findById(token.getId())
                .orElseThrow();

        Instant afterRevocation = Instant.now().plusSeconds(1);

        assertNotNull(result.getRevokedAt());
        assertTrue(result.isRevoked());
        assertFalse(result.isActive());

        assertFalse(
                result.getRevokedAt().isBefore(beforeRevocation)
        );

        assertFalse(
                result.getRevokedAt().isAfter(afterRevocation)
        );
    }

    // Verifies that repeated revocation preserves the original timestamp.
    @Test
    void shouldPreserveOriginalRevocationTimestamp() {

        RefreshToken token = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        revokeAndSaveToken(token);

        entityManager.clear();

        RefreshToken revokedToken = refreshTokenRepository
                .findById(token.getId())
                .orElseThrow();

        Instant originalRevokedAt = revokedToken.getRevokedAt();

        revokeAndSaveToken(revokedToken);

        entityManager.clear();

        RefreshToken result = refreshTokenRepository
                .findById(token.getId())
                .orElseThrow();

        assertNotNull(originalRevokedAt);

        assertEquals(
                originalRevokedAt,
                result.getRevokedAt()
        );
    }

    // Verifies that revoking one token does not modify other token records.
    @Test
    void shouldNotRevokeUnrelatedTokens() {

        RefreshToken targetToken = createAndSaveToken(
                user,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken sameFamilyToken = createAndSaveToken(
                user,
                SECOND_TOKEN_HASH,
                familyId,
                expiresAt
        );

        RefreshToken otherFamilyToken = createAndSaveToken(
                user,
                THIRD_TOKEN_HASH,
                otherFamilyId,
                expiresAt
        );

        RefreshToken otherUserToken = createAndSaveToken(
                otherUser,
                FOURTH_TOKEN_HASH,
                UUID.randomUUID(),
                expiresAt
        );

        revokeAndSaveToken(targetToken);

        entityManager.clear();

        assertTrue(
                refreshTokenRepository
                        .findById(targetToken.getId())
                        .orElseThrow()
                        .isRevoked()
        );

        assertTrue(
                refreshTokenRepository
                        .findById(sameFamilyToken.getId())
                        .orElseThrow()
                        .isActive()
        );

        assertTrue(
                refreshTokenRepository
                        .findById(otherFamilyToken.getId())
                        .orElseThrow()
                        .isActive()
        );

        assertTrue(
                refreshTokenRepository
                        .findById(otherUserToken.getId())
                        .orElseThrow()
                        .isActive()
        );
    }

    // Verifies that refresh tokens cannot be persisted without an owner.
    @Test
    void shouldRejectTokenWithoutUser() {

        RefreshToken token = new RefreshToken(
                null,
                TOKEN_HASH,
                familyId,
                expiresAt
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> refreshTokenRepository.saveAndFlush(token)
        );
    }

    // Verifies that refresh tokens require a stored token hash.
    @Test
    void shouldRejectTokenWithoutHash() {

        RefreshToken token = new RefreshToken(
                user,
                null,
                familyId,
                expiresAt
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> refreshTokenRepository.saveAndFlush(token)
        );
    }

    // Verifies that refresh tokens require a session family identifier.
    @Test
    void shouldRejectTokenWithoutFamilyId() {

        RefreshToken token = new RefreshToken(
                user,
                TOKEN_HASH,
                null,
                expiresAt
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> refreshTokenRepository.saveAndFlush(token)
        );
    }

    // Verifies that refresh tokens require an expiration timestamp.
    @Test
    void shouldRejectTokenWithoutExpiration() {

        RefreshToken token = new RefreshToken(
                user,
                TOKEN_HASH,
                familyId,
                null
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> refreshTokenRepository.saveAndFlush(token)
        );
    }

    // Creates and persists a refresh token with the supplied session details.
    private RefreshToken createAndSaveToken(
            User owner,
            String tokenHash,
            UUID tokenFamilyId,
            Instant expiration) {

        RefreshToken token = new RefreshToken(
                owner,
                tokenHash,
                tokenFamilyId,
                expiration
        );

        return refreshTokenRepository.saveAndFlush(token);
    }

    // Revokes a refresh token and flushes the updated record.
    private void revokeAndSaveToken(RefreshToken token) {

        token.revoke();

        refreshTokenRepository.saveAndFlush(token);
    }

    // Extracts token identifiers for order-independent query assertions.
    private Set<Long> extractTokenIds(List<RefreshToken> tokens) {

        return tokens.stream()
                .map(RefreshToken::getId)
                .collect(Collectors.toSet());
    }
}