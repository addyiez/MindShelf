package com.mindshelf.auth.token;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies secure refresh token creation, rotation and session revocation.
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final Long USER_ID = 1L;

    private static final Long OTHER_USER_ID = 2L;

    private static final long REFRESH_TOKEN_EXPIRATION = 604800L;

    private static final String RAW_TOKEN = "a".repeat(43);

    private static final String INVALID_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private User user;

    @Mock
    private User otherUser;

    private RefreshTokenService refreshTokenService;

    private UUID familyId;

    private Instant expiresAt;

    private String tokenHash;

    // Initializes the service and independent token fixtures.
    @BeforeEach
    void setUp() {

        refreshTokenService = new RefreshTokenService(
                refreshTokenRepository,
                userRepository
        );

        ReflectionTestUtils.setField(
                refreshTokenService,
                "refreshTokenExpiration",
                REFRESH_TOKEN_EXPIRATION
        );

        familyId = UUID.randomUUID();

        expiresAt = Instant.now().plusSeconds(3600);

        tokenHash = calculateHash(RAW_TOKEN);
    }

    // Verifies that a refresh token is successfully issued.
    @Test
    void shouldCreateRefreshToken() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        assertNotNull(result);
        assertNotNull(result.token());
        assertFalse(result.token().isBlank());
        assertSame(user, result.user());
        assertNotNull(result.expiresAt());

        verify(refreshTokenRepository)
                .save(any(RefreshToken.class));
    }

    // Verifies that generated tokens use the expected URL-safe format.
    @Test
    void shouldGenerateUrlSafeRefreshToken() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        assertEquals(43, result.token().length());

        assertTrue(
                result.token().matches("[A-Za-z0-9_-]{43}")
        );

        assertFalse(result.token().contains("="));
    }

    // Verifies that generated tokens contain 32 decoded random bytes.
    @Test
    void shouldGenerateTokenWithExpectedByteLength() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        byte[] decodedToken = Base64.getUrlDecoder()
                .decode(result.token());

        assertEquals(32, decodedToken.length);
    }

    // Verifies that independently issued tokens are different.
    @Test
    void shouldGenerateUniqueRefreshTokens() {

        mockUserLock();

        RefreshTokenResult firstResult =
                refreshTokenService.createRefreshToken(user);

        RefreshTokenResult secondResult =
                refreshTokenService.createRefreshToken(user);

        assertNotEquals(
                firstResult.token(),
                secondResult.token()
        );

        verify(refreshTokenRepository, times(2))
                .save(any(RefreshToken.class));
    }

    // Verifies that the stored token hash matches the issued token.
    @Test
    void shouldStoreSha256HashOfRefreshToken() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertEquals(
                calculateHash(result.token()),
                savedToken.getTokenHash()
        );

        assertEquals(64, savedToken.getTokenHash().length());

        assertTrue(
                savedToken.getTokenHash().matches("[a-f0-9]{64}")
        );
    }

    // Verifies that plaintext refresh tokens are not stored in token records.
    @Test
    void shouldNotStoreRawRefreshToken() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertNotEquals(
                result.token(),
                savedToken.getTokenHash()
        );

        assertFalse(
                savedToken.getTokenHash().contains(result.token())
        );
    }

    // Verifies that newly issued tokens belong to the locked user.
    @Test
    void shouldAssociateTokenWithLockedUser() {

        User lockedUser = mock(User.class);

        when(user.getId()).thenReturn(USER_ID);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(lockedUser));

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertSame(lockedUser, result.user());
        assertSame(lockedUser, savedToken.getUser());
    }

    // Verifies that new refresh tokens start in an active state.
    @Test
    void shouldCreateActiveRefreshToken() {

        mockUserLock();

        refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertTrue(savedToken.isActive());
        assertFalse(savedToken.isExpired());
        assertFalse(savedToken.isRevoked());
        assertNull(savedToken.getRevokedAt());
    }

    // Verifies that newly issued tokens receive a session family ID.
    @Test
    void shouldAssignFamilyIdToNewToken() {

        mockUserLock();

        refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertNotNull(savedToken.getFamilyId());
    }

    // Verifies that independent login sessions receive different family IDs.
    @Test
    void shouldCreateIndependentTokenFamilies() {

        mockUserLock();

        refreshTokenService.createRefreshToken(user);
        refreshTokenService.createRefreshToken(user);

        ArgumentCaptor<RefreshToken> captor =
                ArgumentCaptor.forClass(RefreshToken.class);

        verify(refreshTokenRepository, times(2))
                .save(captor.capture());

        List<RefreshToken> savedTokens = captor.getAllValues();

        assertNotEquals(
                savedTokens.get(0).getFamilyId(),
                savedTokens.get(1).getFamilyId()
        );
    }

    // Verifies that new sessions use the configured token lifetime.
    @Test
    void shouldUseConfiguredRefreshTokenExpiration() {

        mockUserLock();

        Instant beforeCreation = Instant.now();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        Instant afterCreation = Instant.now();

        assertFalse(
                result.expiresAt().isBefore(
                        beforeCreation.plusSeconds(
                                REFRESH_TOKEN_EXPIRATION
                        )
                )
        );

        assertFalse(
                result.expiresAt().isAfter(
                        afterCreation.plusSeconds(
                                REFRESH_TOKEN_EXPIRATION
                        )
                )
        );
    }

    // Verifies that the response and stored token share the same expiration.
    @Test
    void shouldReturnStoredTokenExpiration() {

        mockUserLock();

        RefreshTokenResult result =
                refreshTokenService.createRefreshToken(user);

        RefreshToken savedToken = captureSavedToken();

        assertEquals(
                savedToken.getExpiresAt(),
                result.expiresAt()
        );
    }

    // Verifies that the user is locked before a new token is saved.
    @Test
    void shouldLockUserBeforeCreatingToken() {

        mockUserLock();

        refreshTokenService.createRefreshToken(user);

        InOrder inOrder = inOrder(
                userRepository,
                refreshTokenRepository
        );

        inOrder.verify(userRepository)
                .findByIdForUpdate(USER_ID);

        inOrder.verify(refreshTokenRepository)
                .save(any(RefreshToken.class));
    }

    // Verifies that token creation fails when the user no longer exists.
    @Test
    void shouldRejectTokenCreationForMissingUser() {

        when(user.getId()).thenReturn(USER_ID);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refreshTokenService.createRefreshToken(user)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );

        verifyNoInteractions(refreshTokenRepository);
    }

    // Verifies that a valid refresh token can be rotated.
    @Test
    void shouldRotateValidRefreshToken() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        RefreshTokenResult result =
                refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        assertNotNull(result);
        assertNotEquals(RAW_TOKEN, result.token());
        assertSame(user, result.user());

        verify(refreshTokenRepository)
                .save(any(RefreshToken.class));
    }

    // Verifies that rotation revokes the previously issued token.
    @Test
    void shouldRevokeOldTokenDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        assertTrue(existingToken.isRevoked());
        assertFalse(existingToken.isActive());
        assertNotNull(existingToken.getRevokedAt());
    }

    // Verifies that the replacement token is active after rotation.
    @Test
    void shouldCreateActiveReplacementToken() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        RefreshToken replacementToken = captureSavedToken();

        assertTrue(replacementToken.isActive());
        assertFalse(replacementToken.isRevoked());
        assertFalse(replacementToken.isExpired());
    }

    // Verifies that rotation preserves the original session family.
    @Test
    void shouldPreserveFamilyIdDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        RefreshToken replacementToken = captureSavedToken();

        assertEquals(
                existingToken.getFamilyId(),
                replacementToken.getFamilyId()
        );
    }

    // Verifies that rotation does not extend the original session lifetime.
    @Test
    void shouldPreserveExpirationDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        RefreshTokenResult result =
                refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        RefreshToken replacementToken = captureSavedToken();

        assertEquals(
                existingToken.getExpiresAt(),
                replacementToken.getExpiresAt()
        );

        assertEquals(
                existingToken.getExpiresAt(),
                result.expiresAt()
        );
    }

    // Verifies that rotation preserves the original token owner.
    @Test
    void shouldPreserveUserDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        RefreshTokenResult result =
                refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        RefreshToken replacementToken = captureSavedToken();

        assertSame(user, replacementToken.getUser());
        assertSame(user, result.user());
    }

    // Verifies that replacement tokens receive a new matching hash.
    @Test
    void shouldStoreNewTokenHashDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        RefreshTokenResult result =
                refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        RefreshToken replacementToken = captureSavedToken();

        assertNotEquals(
                existingToken.getTokenHash(),
                replacementToken.getTokenHash()
        );

        assertEquals(
                calculateHash(result.token()),
                replacementToken.getTokenHash()
        );
    }

    // Verifies that rotation acquires user and token locks in order.
    @Test
    void shouldAcquireLocksInCorrectOrderDuringRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        InOrder inOrder = inOrder(
                refreshTokenRepository,
                userRepository
        );

        inOrder.verify(refreshTokenRepository)
                .findUserIdByTokenHash(tokenHash);

        inOrder.verify(userRepository)
                .findByIdForUpdate(USER_ID);

        inOrder.verify(refreshTokenRepository)
                .findByTokenHashForUpdate(tokenHash);

        inOrder.verify(refreshTokenRepository)
                .save(any(RefreshToken.class));
    }

    // Verifies that normal rotation does not revoke the entire family.
    @Test
    void shouldNotRevokeFamilyDuringNormalRotation() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        refreshTokenService.rotateRefreshToken(RAW_TOKEN);

        verify(refreshTokenRepository, never())
                .findByFamilyIdAndRevokedAtIsNull(any(UUID.class));
    }

    // Verifies that an unknown refresh token cannot be rotated.
    @Test
    void shouldRejectUnknownRefreshToken() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.empty());

        assertInvalidRotation(RAW_TOKEN);

        verifyNoInteractions(userRepository);

        verify(refreshTokenRepository, never())
                .findByTokenHashForUpdate(anyString());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that rotation fails when the token owner no longer exists.
    @Test
    void shouldRejectRotationForMissingUser() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(USER_ID));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        assertInvalidRotation(RAW_TOKEN);

        verify(refreshTokenRepository, never())
                .findByTokenHashForUpdate(anyString());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that rotation fails if the token disappears before locking.
    @Test
    void shouldRejectTokenMissingDuringLockAcquisition() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(USER_ID));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.empty());

        assertInvalidRotation(RAW_TOKEN);

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that expired refresh tokens cannot be rotated.
    @Test
    void shouldRejectExpiredRefreshToken() {

        RefreshToken expiredToken = new RefreshToken(
                user,
                tokenHash,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        mockTokenLookup(expiredToken);

        assertInvalidRotation(RAW_TOKEN);

        assertTrue(expiredToken.isExpired());
        assertFalse(expiredToken.isRevoked());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));

        verify(refreshTokenRepository, never())
                .findByFamilyIdAndRevokedAtIsNull(any(UUID.class));
    }

    // Verifies that reusing a revoked token is rejected.
    @Test
    void shouldRejectRevokedRefreshToken() {

        RefreshToken revokedToken = createExistingToken();

        revokedToken.revoke();

        mockTokenLookup(revokedToken);

        when(user.getId()).thenReturn(USER_ID);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of());

        assertInvalidRotation(RAW_TOKEN);

        verify(refreshTokenRepository)
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that token reuse revokes remaining tokens in the same family.
    @Test
    void shouldRevokeEntireFamilyWhenTokenReuseIsDetected() {

        RefreshToken revokedToken = createExistingToken();

        revokedToken.revoke();

        RefreshToken firstActiveToken = createToken(
                user,
                "b".repeat(64),
                familyId
        );

        RefreshToken secondActiveToken = createToken(
                user,
                "c".repeat(64),
                familyId
        );

        mockTokenLookup(revokedToken);

        when(user.getId()).thenReturn(USER_ID);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(
                        firstActiveToken,
                        secondActiveToken
                ));

        assertInvalidRotation(RAW_TOKEN);

        assertTrue(firstActiveToken.isRevoked());
        assertTrue(secondActiveToken.isRevoked());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that reuse detection does not request unrelated families.
    @Test
    void shouldNotRevokeUnrelatedFamiliesDuringReuseDetection() {

        RefreshToken revokedToken = createExistingToken();

        revokedToken.revoke();

        RefreshToken affectedToken = createToken(
                user,
                "b".repeat(64),
                familyId
        );

        UUID otherFamilyId = UUID.randomUUID();

        RefreshToken unrelatedToken = createToken(
                user,
                "c".repeat(64),
                otherFamilyId
        );

        RefreshToken otherUserToken = createToken(
                otherUser,
                "d".repeat(64),
                UUID.randomUUID()
        );

        mockTokenLookup(revokedToken);

        when(user.getId()).thenReturn(USER_ID);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(affectedToken));

        assertInvalidRotation(RAW_TOKEN);

        assertTrue(affectedToken.isRevoked());
        assertTrue(unrelatedToken.isActive());
        assertTrue(otherUserToken.isActive());

        verify(refreshTokenRepository)
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        verify(refreshTokenRepository, never())
                .findByFamilyIdAndRevokedAtIsNull(otherFamilyId);

        verify(refreshTokenRepository, never())
                .findByUserIdAndRevokedAtIsNull(anyLong());
    }

    // Verifies that revoked and expired tokens still trigger reuse detection.
    @Test
    void shouldDetectReuseOfExpiredRevokedToken() {

        RefreshToken expiredRevokedToken = new RefreshToken(
                user,
                tokenHash,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        expiredRevokedToken.revoke();

        RefreshToken familyToken = createToken(
                user,
                "b".repeat(64),
                familyId
        );

        mockTokenLookup(expiredRevokedToken);

        when(user.getId()).thenReturn(USER_ID);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(familyToken));

        assertInvalidRotation(RAW_TOKEN);

        assertTrue(familyToken.isRevoked());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that malformed tokens are rejected before database access.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ",
            "invalid-token",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa=",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa+",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa "
    })
    void shouldRejectMalformedRefreshTokenDuringRotation(
            String malformedToken) {

        assertInvalidRotation(malformedToken);

        verifyNoInteractions(
                refreshTokenRepository,
                userRepository
        );
    }

    // Verifies that logout revokes every non-revoked token in the family.
    @Test
    void shouldRevokeTokenFamilyDuringLogout() {

        RefreshToken existingToken = createExistingToken();

        RefreshToken familyToken = createToken(
                user,
                "b".repeat(64),
                familyId
        );

        mockTokenLookup(existingToken);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(
                        existingToken,
                        familyToken
                ));

        refreshTokenService.revokeRefreshToken(RAW_TOKEN);

        assertTrue(existingToken.isRevoked());
        assertTrue(familyToken.isRevoked());

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that logout acquires locks in the expected order.
    @Test
    void shouldAcquireLocksInCorrectOrderDuringLogout() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(existingToken));

        refreshTokenService.revokeRefreshToken(RAW_TOKEN);

        InOrder inOrder = inOrder(
                refreshTokenRepository,
                userRepository
        );

        inOrder.verify(refreshTokenRepository)
                .findUserIdByTokenHash(tokenHash);

        inOrder.verify(userRepository)
                .findByIdForUpdate(USER_ID);

        inOrder.verify(refreshTokenRepository)
                .findByTokenHashForUpdate(tokenHash);

        inOrder.verify(refreshTokenRepository)
                .findByFamilyIdAndRevokedAtIsNull(familyId);
    }

    // Verifies that logout with an unknown well-formed token is harmless.
    @Test
    void shouldIgnoreUnknownTokenDuringLogout() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.empty());

        assertDoesNotThrow(
                () -> refreshTokenService.revokeRefreshToken(RAW_TOKEN)
        );

        verifyNoInteractions(userRepository);

        verify(refreshTokenRepository, never())
                .findByTokenHashForUpdate(anyString());

        verify(refreshTokenRepository, never())
                .findByFamilyIdAndRevokedAtIsNull(any(UUID.class));
    }

    // Verifies that logout is harmless if the token disappears after lookup.
    @Test
    void shouldIgnoreTokenMissingDuringLogoutLock() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(USER_ID));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.empty());

        assertDoesNotThrow(
                () -> refreshTokenService.revokeRefreshToken(RAW_TOKEN)
        );

        verify(refreshTokenRepository, never())
                .findByFamilyIdAndRevokedAtIsNull(any(UUID.class));
    }

    // Verifies that logout fails when the identified token owner is missing.
    @Test
    void shouldRejectLogoutForMissingUser() {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(USER_ID));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refreshTokenService.revokeRefreshToken(RAW_TOKEN)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );

        verify(refreshTokenRepository, never())
                .findByTokenHashForUpdate(anyString());
    }

    // Verifies that repeated logout preserves the original revocation time.
    @Test
    void shouldAllowRepeatedLogout() {

        RefreshToken existingToken = createExistingToken();

        mockTokenLookup(existingToken);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(existingToken))
                .thenReturn(List.of());

        refreshTokenService.revokeRefreshToken(RAW_TOKEN);

        Instant originalRevokedAt = existingToken.getRevokedAt();

        assertDoesNotThrow(
                () -> refreshTokenService.revokeRefreshToken(RAW_TOKEN)
        );

        assertNotNull(originalRevokedAt);

        assertEquals(
                originalRevokedAt,
                existingToken.getRevokedAt()
        );

        verify(refreshTokenRepository, times(2))
                .findByFamilyIdAndRevokedAtIsNull(familyId);
    }

    // Verifies that logout can revoke an expired token family.
    @Test
    void shouldRevokeExpiredTokenDuringLogout() {

        RefreshToken expiredToken = new RefreshToken(
                user,
                tokenHash,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        mockTokenLookup(expiredToken);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(expiredToken));

        refreshTokenService.revokeRefreshToken(RAW_TOKEN);

        assertTrue(expiredToken.isExpired());
        assertTrue(expiredToken.isRevoked());
        assertFalse(expiredToken.isActive());
    }

    // Verifies that logout affects only the requested session family.
    @Test
    void shouldNotRevokeOtherSessionsDuringLogout() {

        RefreshToken existingToken = createExistingToken();

        RefreshToken unrelatedToken = createToken(
                user,
                "b".repeat(64),
                UUID.randomUUID()
        );

        RefreshToken otherUserToken = createToken(
                otherUser,
                "c".repeat(64),
                UUID.randomUUID()
        );

        mockTokenLookup(existingToken);

        when(refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId))
                .thenReturn(List.of(existingToken));

        refreshTokenService.revokeRefreshToken(RAW_TOKEN);

        assertTrue(existingToken.isRevoked());
        assertTrue(unrelatedToken.isActive());
        assertTrue(otherUserToken.isActive());

        verify(refreshTokenRepository)
                .findByFamilyIdAndRevokedAtIsNull(familyId);

        verify(refreshTokenRepository, never())
                .findByUserIdAndRevokedAtIsNull(anyLong());
    }

    // Verifies that malformed logout tokens are rejected before database access.
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ",
            "invalid-token",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa=",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa+",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa/",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa "
    })
    void shouldRejectMalformedRefreshTokenDuringLogout(
            String malformedToken) {

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refreshTokenService.revokeRefreshToken(
                        malformedToken
                )
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );

        verifyNoInteractions(
                refreshTokenRepository,
                userRepository
        );
    }

    // Verifies that all sessions belonging to a user can be revoked.
    @Test
    void shouldRevokeAllUserTokens() {

        RefreshToken firstToken = createExistingToken();

        RefreshToken secondToken = createToken(
                user,
                "b".repeat(64),
                UUID.randomUUID()
        );

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(firstToken, secondToken));

        refreshTokenService.revokeAllUserTokens(USER_ID);

        assertTrue(firstToken.isRevoked());
        assertTrue(secondToken.isRevoked());
    }

    // Verifies that user-wide revocation acquires the user lock first.
    @Test
    void shouldLockUserBeforeRevokingAllTokens() {

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of());

        refreshTokenService.revokeAllUserTokens(USER_ID);

        InOrder inOrder = inOrder(
                userRepository,
                refreshTokenRepository
        );

        inOrder.verify(userRepository)
                .findByIdForUpdate(USER_ID);

        inOrder.verify(refreshTokenRepository)
                .findByUserIdAndRevokedAtIsNull(USER_ID);
    }

    // Verifies that user-wide revocation leaves unrelated users unaffected.
    @Test
    void shouldNotRevokeTokensBelongingToOtherUsers() {

        RefreshToken ownedToken = createExistingToken();

        RefreshToken otherUserToken = createToken(
                otherUser,
                "b".repeat(64),
                UUID.randomUUID()
        );

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(ownedToken));

        refreshTokenService.revokeAllUserTokens(USER_ID);

        assertTrue(ownedToken.isRevoked());
        assertTrue(otherUserToken.isActive());

        verify(refreshTokenRepository)
                .findByUserIdAndRevokedAtIsNull(USER_ID);

        verify(refreshTokenRepository, never())
                .findByUserIdAndRevokedAtIsNull(OTHER_USER_ID);
    }

    // Verifies that revoking sessions for a user without tokens is harmless.
    @Test
    void shouldAllowRevocationWhenUserHasNoTokens() {

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of());

        assertDoesNotThrow(
                () -> refreshTokenService.revokeAllUserTokens(USER_ID)
        );

        verify(refreshTokenRepository, never())
                .save(any(RefreshToken.class));
    }

    // Verifies that user-wide revocation rejects a missing user.
    @Test
    void shouldRejectRevocationForMissingUser() {

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refreshTokenService.revokeAllUserTokens(USER_ID)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );

        verifyNoInteractions(refreshTokenRepository);
    }

    // Verifies that user-wide revocation also includes expired tokens.
    @Test
    void shouldRevokeExpiredTokensDuringUserWideRevocation() {

        RefreshToken expiredToken = new RefreshToken(
                user,
                tokenHash,
                familyId,
                Instant.now().minusSeconds(3600)
        );

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(USER_ID))
                .thenReturn(List.of(expiredToken));

        refreshTokenService.revokeAllUserTokens(USER_ID);

        assertTrue(expiredToken.isExpired());
        assertTrue(expiredToken.isRevoked());
        assertFalse(expiredToken.isActive());
    }

    // Verifies that token results redact sensitive information.
    @Test
    void shouldRedactSensitiveRefreshTokenResultDetails() {

        RefreshTokenResult result = new RefreshTokenResult(
                RAW_TOKEN,
                user,
                expiresAt
        );

        assertEquals(
                "RefreshTokenResult[REDACTED]",
                result.toString()
        );

        assertFalse(result.toString().contains(RAW_TOKEN));
        assertFalse(result.toString().contains(expiresAt.toString()));
    }

    // Configures successful user locking for token creation.
    private void mockUserLock() {

        when(user.getId()).thenReturn(USER_ID);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
    }

    // Configures successful owner lookup and token locking.
    private void mockTokenLookup(RefreshToken existingToken) {

        when(refreshTokenRepository.findUserIdByTokenHash(tokenHash))
                .thenReturn(Optional.of(USER_ID));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));

        when(refreshTokenRepository.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(existingToken));
    }

    // Creates a valid existing refresh token for rotation tests.
    private RefreshToken createExistingToken() {

        return new RefreshToken(
                user,
                tokenHash,
                familyId,
                expiresAt
        );
    }

    // Creates an independent token with the supplied owner and family.
    private RefreshToken createToken(
            User owner,
            String hash,
            UUID tokenFamilyId) {

        return new RefreshToken(
                owner,
                hash,
                tokenFamilyId,
                expiresAt
        );
    }

    // Captures the token record passed to the repository.
    private RefreshToken captureSavedToken() {

        ArgumentCaptor<RefreshToken> captor =
                ArgumentCaptor.forClass(RefreshToken.class);

        verify(refreshTokenRepository)
                .save(captor.capture());

        return captor.getValue();
    }

    // Calculates the expected SHA-256 hash for token assertions.
    private String calculateHash(String rawToken) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(
                            rawToken.getBytes(StandardCharsets.UTF_8)
                    )
            );

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 algorithm is unavailable",
                    exception
            );
        }
    }

    // Verifies that invalid rotation attempts return the expected error.
    private void assertInvalidRotation(String rawToken) {

        RefreshTokenException exception = assertThrows(
                RefreshTokenException.class,
                () -> refreshTokenService.rotateRefreshToken(rawToken)
        );

        assertEquals(
                INVALID_TOKEN_MESSAGE,
                exception.getMessage()
        );
    }
}