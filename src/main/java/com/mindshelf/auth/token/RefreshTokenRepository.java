package com.mindshelf.auth.token;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Provides persistence operations for refresh tokens and token families.
public interface RefreshTokenRepository
        extends JpaRepository<RefreshToken, Long> {

    // Retrieves the user ID associated with a refresh token.
    @Query("""
            SELECT token.user.id
            FROM RefreshToken token
            WHERE token.tokenHash = :tokenHash
            """)
    Optional<Long> findUserIdByTokenHash(
            @Param("tokenHash") String tokenHash
    );

    // Retrieves and locks a refresh token during rotation.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT token
            FROM RefreshToken token
            WHERE token.tokenHash = :tokenHash
            """)
    Optional<RefreshToken> findByTokenHashForUpdate(
            @Param("tokenHash") String tokenHash
    );

    // Retrieves non-revoked tokens belonging to a token family.
    List<RefreshToken> findByFamilyIdAndRevokedAtIsNull(
            UUID familyId
    );

    // Retrieves all non-revoked tokens belonging to a user.
    List<RefreshToken> findByUserIdAndRevokedAtIsNull(
            Long userId
    );
}