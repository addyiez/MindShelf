package com.mindshelf.ai.credential;

import com.mindshelf.auth.User;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

// Stores encrypted AI credentials belonging to a user.
@Entity
@Table(
        name = "user_ai_credentials",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_user_ai_credentials_user_provider",
                        columnNames = {"user_id", "provider"}
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserAiCredential {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            updatable = false
    )
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(
            nullable = false,
            length = 30,
            updatable = false
    )
    private AiProvider provider;

    @Column(
            name = "encrypted_api_key",
            nullable = false,
            columnDefinition = "TEXT"
    )
    private String encryptedApiKey;

    @Column(
            name = "encryption_nonce",
            nullable = false,
            length = 24
    )
    private String encryptionNonce;

    @Column(
            name = "encryption_key_version",
            nullable = false
    )
    private Integer encryptionKeyVersion;

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(
            name = "updated_at",
            nullable = false
    )
    private Instant updatedAt;

    // Creates an encrypted credential for a specific user and provider.
    public UserAiCredential(
            User user,
            AiProvider provider,
            String encryptedApiKey,
            String encryptionNonce,
            Integer encryptionKeyVersion
    ) {

        this.user = Objects.requireNonNull(
                user,
                "Credential owner is required"
        );

        this.provider = Objects.requireNonNull(
                provider,
                "AI provider is required"
        );

        updateEncryptedCredential(
                encryptedApiKey,
                encryptionNonce,
                encryptionKeyVersion
        );
    }

    // Replaces the encrypted credential and its encryption metadata.
    public void updateEncryptedCredential(
            String encryptedApiKey,
            String encryptionNonce,
            Integer encryptionKeyVersion
    ) {

        if (encryptedApiKey == null
                || encryptedApiKey.isBlank()) {

            throw new IllegalArgumentException(
                    "Encrypted API key is required"
            );
        }

        if (encryptionNonce == null
                || encryptionNonce.isBlank()) {

            throw new IllegalArgumentException(
                    "Encryption nonce is required"
            );
        }

        if (encryptionKeyVersion == null
                || encryptionKeyVersion <= 0) {

            throw new IllegalArgumentException(
                    "Valid encryption key version is required"
            );
        }

        this.encryptedApiKey = encryptedApiKey;
        this.encryptionNonce = encryptionNonce;
        this.encryptionKeyVersion = encryptionKeyVersion;
    }

    // Initializes timestamps before inserting a credential.
    @PrePersist
    private void onCreate() {

        Instant now = Instant.now();

        createdAt = now;
        updatedAt = now;
    }

    // Updates the modification timestamp before persistence.
    @PreUpdate
    private void onUpdate() {

        updatedAt = Instant.now();
    }
}