package com.mindshelf.auth;

import com.mindshelf.support.MockAiServices;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

// Verifies user persistence, database constraints and repository queries.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
@Transactional
class UserRepositoryTest {

    private static final String USER_NAME = "MindShelf User";

    private static final String USER_EMAIL = "user@example.com";

    private static final String PASSWORD_HASH = "test-password-hash";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    // Verifies that a registered user is saved and retrieved correctly.
    @Test
    void shouldSaveAndRetrieveUser() {

        User savedUser = createAndSaveUser();

        entityManager.clear();

        User result = userRepository.findById(savedUser.getId())
                .orElseThrow();

        assertNotNull(result.getId());
        assertEquals(savedUser.getId(), result.getId());
        assertEquals(USER_NAME, result.getName());
        assertEquals(USER_EMAIL, result.getEmail());
        assertEquals(PASSWORD_HASH, result.getPasswordHash());
        assertEquals(UserRole.USER, result.getRole());
    }

    // Verifies that a registered user can be retrieved by email.
    @Test
    void shouldFindUserByEmail() {

        User savedUser = createAndSaveUser();

        entityManager.clear();

        Optional<User> result =
                userRepository.findByEmail(USER_EMAIL);

        assertTrue(result.isPresent());
        assertEquals(savedUser.getId(), result.get().getId());
        assertEquals(USER_EMAIL, result.get().getEmail());
    }

    // Verifies that an unregistered email returns an empty result.
    @Test
    void shouldReturnEmptyWhenEmailDoesNotExist() {

        Optional<User> result =
                userRepository.findByEmail("unknown@example.com");

        assertTrue(result.isEmpty());
    }

    // Verifies that an existing email is detected correctly.
    @Test
    void shouldReturnTrueWhenEmailExists() {

        createAndSaveUser();

        entityManager.clear();

        assertTrue(userRepository.existsByEmail(USER_EMAIL));
    }

    // Verifies that an unregistered email is not detected.
    @Test
    void shouldReturnFalseWhenEmailDoesNotExist() {

        assertFalse(
                userRepository.existsByEmail("unknown@example.com")
        );
    }

    // Verifies that PostgreSQL prevents duplicate email addresses.
    @Test
    void shouldRejectDuplicateEmail() {

        createAndSaveUser();

        User duplicateUser = new User(
                "Another User",
                USER_EMAIL,
                "another-password-hash"
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(duplicateUser)
        );
    }

    // Verifies that new users receive the default USER role.
    @Test
    void shouldAssignDefaultUserRole() {

        User savedUser = createAndSaveUser();

        entityManager.clear();

        User result = userRepository.findById(savedUser.getId())
                .orElseThrow();

        assertEquals(UserRole.USER, result.getRole());
    }

    // Verifies that password hashes are preserved during persistence.
    @Test
    void shouldPreservePasswordHash() {

        String passwordHash =
                "$argon2id$v=19$m=19456,t=2,p=1$"
                        + "dGVzdHNhbHQ$"
                        + "dGVzdGhhc2g";

        User user = new User(
                USER_NAME,
                USER_EMAIL,
                passwordHash
        );

        User savedUser = userRepository.saveAndFlush(user);

        entityManager.clear();

        User result = userRepository.findById(savedUser.getId())
                .orElseThrow();

        assertEquals(passwordHash, result.getPasswordHash());
    }

    // Verifies that creation and modification timestamps are initialized.
    @Test
    void shouldInitializeTimestamps() {

        User savedUser = createAndSaveUser();

        entityManager.clear();

        User result = userRepository.findById(savedUser.getId())
                .orElseThrow();

        assertNotNull(result.getCreatedAt());
        assertNotNull(result.getUpdatedAt());

        assertEquals(
                result.getCreatedAt(),
                result.getUpdatedAt()
        );
    }

    // Verifies that the creation timestamp is within the persistence period.
    @Test
    void shouldStoreValidCreationTimestamp() {

        Instant beforeSave = Instant.now().minusSeconds(1);

        User savedUser = createAndSaveUser();

        entityManager.clear();

        User result = userRepository.findById(savedUser.getId())
                .orElseThrow();

        Instant afterSave = Instant.now().plusSeconds(1);

        assertFalse(result.getCreatedAt().isBefore(beforeSave));
        assertFalse(result.getCreatedAt().isAfter(afterSave));
    }

    // Verifies that different email addresses can be registered independently.
    @Test
    void shouldAllowUsersWithDifferentEmails() {

        User firstUser = createAndSaveUser();

        User secondUser = userRepository.saveAndFlush(
                new User(
                        "Second User",
                        "second@example.com",
                        "second-password-hash"
                )
        );

        entityManager.clear();

        assertNotEquals(firstUser.getId(), secondUser.getId());

        assertTrue(userRepository.existsByEmail(USER_EMAIL));

        assertTrue(
                userRepository.existsByEmail("second@example.com")
        );
    }

    // Verifies that a user can be retrieved with a pessimistic write lock.
    @Test
    void shouldFindUserByIdForUpdate() {

        User savedUser = createAndSaveUser();

        entityManager.clear();

        User lockedUser = userRepository
                .findByIdForUpdate(savedUser.getId())
                .orElseThrow();

        assertEquals(savedUser.getId(), lockedUser.getId());
        assertEquals(USER_EMAIL, lockedUser.getEmail());

        assertEquals(
                LockModeType.PESSIMISTIC_WRITE,
                entityManager.getLockMode(lockedUser)
        );
    }

    // Verifies that the locking query returns empty for a nonexistent user.
    @Test
    void shouldReturnEmptyWhenUserToLockDoesNotExist() {

        Optional<User> result =
                userRepository.findByIdForUpdate(Long.MAX_VALUE);

        assertTrue(result.isEmpty());
    }

    // Verifies that PostgreSQL rejects users without an email address.
    @Test
    void shouldRejectNullEmail() {

        User user = new User(
                USER_NAME,
                null,
                PASSWORD_HASH
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(user)
        );
    }

    // Verifies that PostgreSQL rejects users without a password hash.
    @Test
    void shouldRejectNullPasswordHash() {

        User user = new User(
                USER_NAME,
                USER_EMAIL,
                null
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> userRepository.saveAndFlush(user)
        );
    }

    // Creates and persists a registered user for repository testing.
    private User createAndSaveUser() {

        User user = new User(
                USER_NAME,
                USER_EMAIL,
                PASSWORD_HASH
        );

        return userRepository.saveAndFlush(user);
    }
}