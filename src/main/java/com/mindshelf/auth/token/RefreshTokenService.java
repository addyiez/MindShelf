package com.mindshelf.auth.token;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

// Manages secure refresh token creation, rotation and revocation.
@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private static final int TOKEN_LENGTH = 32;

    private static final String INVALID_TOKEN_MESSAGE =
            "Invalid or expired refresh token";

    private static final SecureRandom SECURE_RANDOM =
            new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;

    @Value("${mindshelf.jwt.refresh-token-expiration}")
    private long refreshTokenExpiration;

    // Creates a new refresh token session for an authenticated user.
    @Transactional
    public RefreshTokenResult createRefreshToken(User user) {

        User lockedUser = lockUser(user.getId());

        return issueToken(
                lockedUser,
                UUID.randomUUID(),
                Instant.now().plusSeconds(refreshTokenExpiration)
        );
    }

    // Rotates a valid token and detects reuse of revoked tokens.
    @Transactional(noRollbackFor = RefreshTokenException.class)
    public RefreshTokenResult rotateRefreshToken(String rawToken) {

        RefreshToken existingToken = findAndLockToken(rawToken);

        if (existingToken.isRevoked()) {

            revokeTokenFamily(existingToken.getFamilyId());

            log.warn(
                    "Refresh token reuse detected for user ID: {}",
                    existingToken.getUser().getId()
            );

            throw new RefreshTokenException(INVALID_TOKEN_MESSAGE);
        }

        if (existingToken.isExpired()) {
            throw new RefreshTokenException(INVALID_TOKEN_MESSAGE);
        }

        existingToken.revoke();

        return issueToken(
                existingToken.getUser(),
                existingToken.getFamilyId(),
                existingToken.getExpiresAt()
        );
    }

    // Revokes the refresh token family associated with a logout request.
    @Transactional
    public void revokeRefreshToken(String rawToken) {

        String tokenHash = hashToken(rawToken);

        refreshTokenRepository.findUserIdByTokenHash(tokenHash)
                .ifPresent(userId -> {

                    lockUser(userId);

                    refreshTokenRepository
                            .findByTokenHashForUpdate(tokenHash)
                            .ifPresent(token ->
                                    revokeTokenFamily(token.getFamilyId())
                            );
                });
    }

    // Revokes every refresh token session belonging to a user.
    @Transactional
    public void revokeAllUserTokens(Long userId) {

        lockUser(userId);

        refreshTokenRepository
                .findByUserIdAndRevokedAtIsNull(userId)
                .forEach(RefreshToken::revoke);
    }

    // Generates and persists a refresh token using its SHA-256 hash.
    private RefreshTokenResult issueToken(
            User user,
            UUID familyId,
            Instant expiresAt) {

        String rawToken = generateRawToken();

        RefreshToken refreshToken = new RefreshToken(
                user,
                hashToken(rawToken),
                familyId,
                expiresAt
        );

        refreshTokenRepository.save(refreshToken);

        return new RefreshTokenResult(
                rawToken,
                user,
                expiresAt
        );
    }

    // Identifies the token owner and acquires locks in a consistent order.
    private RefreshToken findAndLockToken(String rawToken) {

        String tokenHash = hashToken(rawToken);

        Long userId = refreshTokenRepository
                .findUserIdByTokenHash(tokenHash)
                .orElseThrow(() ->
                        new RefreshTokenException(INVALID_TOKEN_MESSAGE)
                );

        lockUser(userId);

        return refreshTokenRepository
                .findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() ->
                        new RefreshTokenException(INVALID_TOKEN_MESSAGE)
                );
    }

    // Acquires a database lock for the specified user.
    private User lockUser(Long userId) {

        return userRepository.findByIdForUpdate(userId)
                .orElseThrow(() ->
                        new RefreshTokenException(INVALID_TOKEN_MESSAGE)
                );
    }

    // Revokes all non-revoked tokens belonging to a session family.
    private void revokeTokenFamily(UUID familyId) {

        refreshTokenRepository
                .findByFamilyIdAndRevokedAtIsNull(familyId)
                .forEach(RefreshToken::revoke);
    }

    // Generates a cryptographically secure URL-safe refresh token.
    private String generateRawToken() {

        byte[] randomBytes = new byte[TOKEN_LENGTH];

        SECURE_RANDOM.nextBytes(randomBytes);

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(randomBytes);
    }

    // Validates the token format and generates its SHA-256 hash.
    private String hashToken(String rawToken) {

        if (rawToken == null
                || !rawToken.matches("[A-Za-z0-9_-]{43}")) {

            throw new RefreshTokenException(INVALID_TOKEN_MESSAGE);
        }

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    rawToken.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 algorithm is unavailable",
                    exception
            );
        }
    }
}