package com.mindshelf.ai.credential;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import com.mindshelf.support.MockAiServices;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Verifies credential persistence, constraints and user ownership isolation.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
@Transactional
class UserAiCredentialRepositoryTest {

    private static final String TEST_DATABASE = "mindshelf_test";

    private static final String ENCRYPTED_API_KEY =
            "test-encrypted-api-key";

    private static final String ENCRYPTION_NONCE =
            "dGVzdC1ub25jZTEy";

    private static final Integer KEY_VERSION = 1;

    @Autowired
    private UserAiCredentialRepository credentialRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User firstUser;

    private User secondUser;

    // Verifies the test database and creates independent test users.
    @BeforeEach
    void setUp() {

        String databaseName = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(TEST_DATABASE, databaseName);

        firstUser = createAndSaveUser();
        secondUser = createAndSaveUser();
    }

    // Verifies that an encrypted credential can be persisted.
    @Test
    void shouldSaveAndRetrieveCredential() {

        UserAiCredential saved = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        entityManager.clear();

        UserAiCredential retrieved = credentialRepository
                .findByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
                .orElseThrow();

        assertNotNull(retrieved.getId());
        assertEquals(saved.getId(), retrieved.getId());
        assertEquals(firstUser.getId(), retrieved.getUser().getId());
        assertEquals(AiProvider.GEMINI, retrieved.getProvider());
        assertEquals(ENCRYPTED_API_KEY, retrieved.getEncryptedApiKey());
        assertEquals(ENCRYPTION_NONCE, retrieved.getEncryptionNonce());
        assertEquals(KEY_VERSION, retrieved.getEncryptionKeyVersion());
    }

    // Verifies that timestamps are initialized during persistence.
    @Test
    void shouldInitializeCredentialTimestamps() {

        UserAiCredential credential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        assertNotNull(credential.getCreatedAt());
        assertNotNull(credential.getUpdatedAt());

        assertEquals(
                credential.getCreatedAt(),
                credential.getUpdatedAt()
        );
    }

    // Verifies that the provider is stored using its enum name.
    @Test
    void shouldPersistProviderAsString() {

        UserAiCredential credential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        String provider = jdbcTemplate.queryForObject(
                """
                SELECT provider
                FROM user_ai_credentials
                WHERE id = ?
                """,
                String.class,
                credential.getId()
        );

        assertEquals("GEMINI", provider);
    }

    // Verifies retrieval using the correct user and provider.
    @Test
    void shouldFindCredentialByUserIdAndProvider() {

        UserAiCredential credential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        Optional<UserAiCredential> result =
                credentialRepository.findByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                );

        assertTrue(result.isPresent());
        assertEquals(credential.getId(), result.get().getId());
    }

    // Verifies that an unconfigured provider returns no credential.
    @Test
    void shouldReturnEmptyForUnconfiguredProvider() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);

        Optional<UserAiCredential> result =
                credentialRepository.findByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.OPENAI
                );

        assertTrue(result.isEmpty());
    }

    // Verifies retrieval of multiple credentials for one user.
    @Test
    void shouldFindAllCredentialsForUser() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);
        createAndSaveCredential(firstUser, AiProvider.OPENAI);
        createAndSaveCredential(firstUser, AiProvider.ANTHROPIC);

        List<UserAiCredential> credentials =
                credentialRepository.findByUserId(firstUser.getId());

        assertEquals(3, credentials.size());

        List<AiProvider> providers = credentials.stream()
                .map(UserAiCredential::getProvider)
                .toList();

        assertTrue(providers.containsAll(
                List.of(
                        AiProvider.GEMINI,
                        AiProvider.OPENAI,
                        AiProvider.ANTHROPIC
                )
        ));
    }

    // Verifies that a user without credentials receives an empty list.
    @Test
    void shouldReturnEmptyListWhenUserHasNoCredentials() {

        List<UserAiCredential> credentials =
                credentialRepository.findByUserId(firstUser.getId());

        assertTrue(credentials.isEmpty());
    }

    // Verifies existence detection for a configured provider.
    @Test
    void shouldReturnTrueWhenCredentialExists() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);

        assertTrue(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
        );
    }

    // Verifies existence detection for an unconfigured provider.
    @Test
    void shouldReturnFalseWhenCredentialDoesNotExist() {

        assertFalse(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
        );
    }

    // Verifies that another user's credential does not affect existence checks.
    @Test
    void shouldReturnFalseWhenCredentialBelongsToAnotherUser() {

        createAndSaveCredential(secondUser, AiProvider.GEMINI);

        assertFalse(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
        );
    }

    // Verifies that different users can configure the same provider.
    @Test
    void shouldAllowSameProviderForDifferentUsers() {

        UserAiCredential firstCredential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        UserAiCredential secondCredential = createAndSaveCredential(
                secondUser,
                AiProvider.GEMINI
        );

        assertNotEquals(
                firstCredential.getId(),
                secondCredential.getId()
        );

        assertEquals(
                firstUser.getId(),
                firstCredential.getUser().getId()
        );

        assertEquals(
                secondUser.getId(),
                secondCredential.getUser().getId()
        );
    }

    // Verifies that credential retrieval excludes another user's credentials.
    @Test
    void shouldNotRetrieveCredentialBelongingToAnotherUser() {

        createAndSaveCredential(secondUser, AiProvider.GEMINI);

        Optional<UserAiCredential> result =
                credentialRepository.findByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                );

        assertTrue(result.isEmpty());
    }

    // Verifies that credential listing is restricted to the requested owner.
    @Test
    void shouldReturnOnlyCredentialsBelongingToRequestedUser() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);
        createAndSaveCredential(firstUser, AiProvider.OPENAI);

        createAndSaveCredential(secondUser, AiProvider.GEMINI);
        createAndSaveCredential(secondUser, AiProvider.ANTHROPIC);

        List<UserAiCredential> credentials =
                credentialRepository.findByUserId(firstUser.getId());

        assertEquals(2, credentials.size());

        assertTrue(
                credentials.stream().allMatch(
                        credential -> firstUser.getId().equals(
                                credential.getUser().getId()
                        )
                )
        );

        assertFalse(
                credentials.stream().anyMatch(
                        credential ->
                                credential.getProvider() == AiProvider.ANTHROPIC
                )
        );
    }

    // Verifies that duplicate credentials violate the unique constraint.
    @Test
    void shouldRejectDuplicateCredentialForSameUserAndProvider() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);

        UserAiCredential duplicate = new UserAiCredential(
                firstUser,
                AiProvider.GEMINI,
                "another-encrypted-api-key",
                ENCRYPTION_NONCE,
                KEY_VERSION
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> credentialRepository.saveAndFlush(duplicate)
        );
    }

    // Verifies that credentials cannot reference a nonexistent user.
    @Test
    void shouldRejectCredentialWithNonexistentUser() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        INSERT INTO user_ai_credentials (
                            user_id,
                            provider,
                            encrypted_api_key,
                            encryption_nonce,
                            encryption_key_version,
                            created_at,
                            updated_at
                        )
                        VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                        """,
                        Long.MAX_VALUE,
                        AiProvider.GEMINI.name(),
                        ENCRYPTED_API_KEY,
                        ENCRYPTION_NONCE,
                        KEY_VERSION
                )
        );
    }

    // Verifies that encrypted credential metadata can be replaced.
    @Test
    void shouldUpdateEncryptedCredential() {

        UserAiCredential credential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        String updatedEncryptedKey = "updated-encrypted-api-key";
        String updatedNonce = "dGVzdC1ub25jZTM0";
        Integer updatedKeyVersion = 2;

        credential.updateEncryptedCredential(
                updatedEncryptedKey,
                updatedNonce,
                updatedKeyVersion
        );

        credentialRepository.saveAndFlush(credential);

        entityManager.clear();

        UserAiCredential updated = credentialRepository
                .findByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
                .orElseThrow();

        assertEquals(credential.getId(), updated.getId());
        assertEquals(updatedEncryptedKey, updated.getEncryptedApiKey());
        assertEquals(updatedNonce, updated.getEncryptionNonce());
        assertEquals(updatedKeyVersion, updated.getEncryptionKeyVersion());
        assertEquals(firstUser.getId(), updated.getUser().getId());
        assertEquals(AiProvider.GEMINI, updated.getProvider());
    }

    // Verifies that updating a credential preserves its creation timestamp.
    @Test
    void shouldPreserveCreationTimestampWhenCredentialIsUpdated() {

        UserAiCredential credential = createAndSaveCredential(
                firstUser,
                AiProvider.GEMINI
        );

        entityManager.clear();

        UserAiCredential persisted = credentialRepository
                .findById(credential.getId())
                .orElseThrow();

        Instant originalCreatedAt = persisted.getCreatedAt();
        Instant originalUpdatedAt = persisted.getUpdatedAt();

        persisted.updateEncryptedCredential(
                "updated-encrypted-api-key",
                "dGVzdC1ub25jZTM0",
                2
        );

        credentialRepository.saveAndFlush(persisted);

        entityManager.clear();

        UserAiCredential updated = credentialRepository
                .findById(credential.getId())
                .orElseThrow();

        assertEquals(originalCreatedAt, updated.getCreatedAt());

        assertFalse(
                updated.getUpdatedAt().isBefore(originalUpdatedAt)
        );
    }

    // Verifies deletion using the credential owner and provider.
    @Test
    void shouldDeleteCredentialByUserIdAndProvider() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);

        long deletedCount =
                credentialRepository.deleteByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                );

        credentialRepository.flush();

        assertEquals(1L, deletedCount);

        assertFalse(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
        );
    }

    // Verifies that deleting a missing credential returns zero.
    @Test
    void shouldReturnZeroWhenDeletingNonexistentCredential() {

        long deletedCount =
                credentialRepository.deleteByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                );

        assertEquals(0L, deletedCount);
    }

    // Verifies that credential deletion preserves unrelated credentials.
    @Test
    void shouldPreserveOtherCredentialsWhenDeletingCredential() {

        createAndSaveCredential(firstUser, AiProvider.GEMINI);
        createAndSaveCredential(firstUser, AiProvider.OPENAI);
        createAndSaveCredential(secondUser, AiProvider.GEMINI);

        long deletedCount =
                credentialRepository.deleteByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                );

        credentialRepository.flush();

        entityManager.clear();

        assertEquals(1L, deletedCount);

        assertFalse(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.GEMINI
                )
        );

        assertTrue(
                credentialRepository.existsByUserIdAndProvider(
                        firstUser.getId(),
                        AiProvider.OPENAI
                )
        );

        assertTrue(
                credentialRepository.existsByUserIdAndProvider(
                        secondUser.getId(),
                        AiProvider.GEMINI
                )
        );
    }

    // Creates an independent user for credential repository testing.
    private User createAndSaveUser() {

        User user = new User(
                "MindShelf Test User",
                UUID.randomUUID() + "@example.com",
                "test-password-hash"
        );

        return userRepository.saveAndFlush(user);
    }

    // Persists a credential using dummy encryption values.
    private UserAiCredential createAndSaveCredential(
            User user,
            AiProvider provider
    ) {

        UserAiCredential credential = new UserAiCredential(
                user,
                provider,
                ENCRYPTED_API_KEY,
                ENCRYPTION_NONCE,
                KEY_VERSION
        );

        return credentialRepository.saveAndFlush(credential);
    }
}