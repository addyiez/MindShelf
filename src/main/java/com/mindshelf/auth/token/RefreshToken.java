package com.mindshelf.auth.token;

import com.mindshelf.auth.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

// Represents a securely stored refresh token associated with a user session.
@Entity
@Table(
        name = "refresh_tokens",
        indexes = {
                @Index(
                        name = "idx_refresh_tokens_user_id",
                        columnList = "user_id"
                ),
                @Index(
                        name = "idx_refresh_tokens_expires_at",
                        columnList = "expires_at"
                ),
                @Index(
                        name = "idx_refresh_tokens_family_id",
                        columnList = "family_id"
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(
            name = "token_hash",
            nullable = false,
            unique = true,
            length = 64
    )
    private String tokenHash;

    @Column(name = "family_id", nullable = false, updatable = false)
    private UUID familyId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Creates a refresh token belonging to a user and token family.
    public RefreshToken(
            User user,
            String tokenHash,
            UUID familyId,
            Instant expiresAt) {

        this.user = user;
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.expiresAt = expiresAt;
    }

    // Initializes the token creation timestamp before persistence.
    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }

    // Checks whether the token has reached its expiration time.
    public boolean isExpired() {
        return !expiresAt.isAfter(Instant.now());
    }

    // Checks whether the token has already been revoked.
    public boolean isRevoked() {
        return revokedAt != null;
    }

    // Checks whether the token is still active.
    public boolean isActive() {
        return !isExpired() && !isRevoked();
    }

    // Revokes the token while preserving its original revocation timestamp.
    public void revoke() {
        if (!isRevoked()) {
            revokedAt = Instant.now();
        }
    }
}