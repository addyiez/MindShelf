package com.mindshelf.ai.credential;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// Provides database operations for user-owned AI credentials.
public interface UserAiCredentialRepository
        extends JpaRepository<UserAiCredential, Long> {

    // Retrieves a credential belonging to a specific user and provider.
    Optional<UserAiCredential> findByUserIdAndProvider(
            Long userId,
            AiProvider provider
    );

    // Retrieves all AI credentials belonging to a specific user.
    List<UserAiCredential> findByUserId(Long userId);

    // Checks whether a user has configured credentials for a provider.
    boolean existsByUserIdAndProvider(
            Long userId,
            AiProvider provider
    );

    // Deletes a credential belonging to a specific user and provider.
    long deleteByUserIdAndProvider(
            Long userId,
            AiProvider provider
    );
}