package com.mindshelf.knowledge;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import com.mindshelf.support.MockAiServices;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

// Verifies knowledge item persistence and user-level data isolation.
@SpringBootTest
@ActiveProfiles("test")
@MockAiServices
@Transactional
class KnowledgeItemRepositoryTest {

    @Autowired
    private KnowledgeItemRepository knowledgeItemRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User owner;
    private User otherUser;

    // Creates two independent users before each test.
    @BeforeEach
    void setUp() {

        owner = userRepository.saveAndFlush(
                new User(
                        "Knowledge Owner",
                        "owner@example.com",
                        "test-password-hash"
                )
        );

        otherUser = userRepository.saveAndFlush(
                new User(
                        "Other User",
                        "other@example.com",
                        "test-password-hash"
                )
        );
    }

    // Verifies that an owned knowledge item is saved and retrieved correctly.
    @Test
    void shouldSaveAndRetrieveKnowledgeItem() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Spring Boot Guide",
                "https://example.com/spring-boot",
                "Learning Spring Boot and Spring Data JPA."
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        Optional<KnowledgeItem> retrievedItem =
                knowledgeItemRepository.findByIdAndUserId(
                        savedItem.getId(),
                        owner.getId()
                );

        // Assert
        assertTrue(retrievedItem.isPresent());

        KnowledgeItem result = retrievedItem.get();

        assertEquals(savedItem.getId(), result.getId());
        assertEquals(owner.getId(), result.getUser().getId());
        assertEquals("Spring Boot Guide", result.getTitle());

        assertEquals(
                "https://example.com/spring-boot",
                result.getSourceUrl()
        );

        assertEquals(
                "Learning Spring Boot and Spring Data JPA.",
                result.getContent()
        );

        assertEquals(
                KnowledgeItemStatus.PENDING,
                result.getStatus()
        );

        assertEquals(
                KnowledgeIndexingStatus.PENDING,
                result.getIndexingStatus()
        );

        assertNotNull(result.getCreatedAt());
        assertNotNull(result.getUpdatedAt());
    }

    // Verifies that content exceeding 255 characters is preserved.
    @Test
    void shouldSaveAndRetrieveLongContent() {

        // Arrange
        String longContent =
                "Spring Boot simplifies Java application development. "
                        .repeat(100);

        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Detailed Spring Boot Documentation",
                "https://example.com/spring-boot",
                longContent
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        KnowledgeItem result = knowledgeItemRepository
                .findByIdAndUserId(
                        savedItem.getId(),
                        owner.getId()
                )
                .orElseThrow();

        // Assert
        assertTrue(result.getContent().length() > 255);
        assertEquals(longContent, result.getContent());
    }

    // Verifies that long AI-generated summaries are preserved.
    @Test
    void shouldSaveAndRetrieveLongSummary() {

        // Arrange
        String longSummary =
                "Spring Boot provides production-ready features. "
                        .repeat(50);

        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Spring Boot Features",
                "https://example.com/spring-boot",
                "Spring Boot documentation content."
        );

        item.setSummary(longSummary);
        item.setStatus(KnowledgeItemStatus.COMPLETED);

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        KnowledgeItem result = knowledgeItemRepository
                .findByIdAndUserId(
                        savedItem.getId(),
                        owner.getId()
                )
                .orElseThrow();

        // Assert
        assertTrue(result.getSummary().length() > 255);
        assertEquals(longSummary, result.getSummary());

        assertEquals(
                KnowledgeItemStatus.COMPLETED,
                result.getStatus()
        );
    }

    // Verifies that Unicode characters are stored without corruption.
    @Test
    void shouldPreserveUnicodeCharacters() {

        // Arrange
        String content =
                "If you\u2019re learning Spring Boot \u2014 "
                        + "OpenJDK\u2122 and Apache Tomcat\u00AE "
                        + "are useful technologies.";

        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Unicode Content Test",
                "https://example.com/unicode",
                content
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        KnowledgeItem result = knowledgeItemRepository
                .findByIdAndUserId(
                        savedItem.getId(),
                        owner.getId()
                )
                .orElseThrow();

        // Assert
        assertEquals(content, result.getContent());
    }

    // Verifies that pending owned items are returned in ascending ID order.
    @Test
    void shouldReturnOnlyPendingKnowledgeItemsOrderedById() {

        // Arrange
        KnowledgeItem firstPendingItem = new KnowledgeItem(
                owner,
                "Spring Boot",
                null,
                "Spring Boot content"
        );

        firstPendingItem.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        KnowledgeItem completedItem = new KnowledgeItem(
                owner,
                "Redis",
                null,
                "Redis content"
        );

        completedItem.setIndexingStatus(
                KnowledgeIndexingStatus.COMPLETED
        );

        KnowledgeItem secondPendingItem = new KnowledgeItem(
                otherUser,
                "PostgreSQL",
                null,
                "PostgreSQL content"
        );

        secondPendingItem.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        KnowledgeItem failedItem = new KnowledgeItem(
                otherUser,
                "Docker",
                null,
                "Docker content"
        );

        failedItem.setIndexingStatus(
                KnowledgeIndexingStatus.FAILED
        );

        knowledgeItemRepository.saveAllAndFlush(
                List.of(
                        firstPendingItem,
                        completedItem,
                        secondPendingItem,
                        failedItem
                )
        );

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository
                        .findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
                                KnowledgeIndexingStatus.PENDING
                        );

        // Assert
        assertEquals(2, results.size());

        assertEquals(
                firstPendingItem.getId(),
                results.get(0).getId()
        );

        assertEquals(
                secondPendingItem.getId(),
                results.get(1).getId()
        );

        assertTrue(
                results.stream().allMatch(item ->
                        item.getIndexingStatus()
                                == KnowledgeIndexingStatus.PENDING
                )
        );

        assertTrue(
                results.stream().allMatch(item ->
                        item.getUser() != null
                )
        );
    }

    // Verifies that no items are returned when indexing is already completed.
    @Test
    void shouldReturnEmptyListWhenNoPendingKnowledgeItemsExist() {

        // Arrange
        KnowledgeItem completedItem = new KnowledgeItem(
                owner,
                "Spring Boot",
                null,
                "Spring Boot content"
        );

        completedItem.setIndexingStatus(
                KnowledgeIndexingStatus.COMPLETED
        );

        knowledgeItemRepository.saveAndFlush(completedItem);

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository
                        .findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
                                KnowledgeIndexingStatus.PENDING
                        );

        // Assert
        assertTrue(results.isEmpty());
    }

    // Verifies that a user can retrieve only their own knowledge items.
    @Test
    void shouldReturnOnlyKnowledgeItemsBelongingToUser() {

        // Arrange
        KnowledgeItem firstOwnedItem = new KnowledgeItem(
                owner,
                "Spring Boot",
                null,
                "Spring Boot content"
        );

        KnowledgeItem secondOwnedItem = new KnowledgeItem(
                owner,
                "PostgreSQL",
                null,
                "PostgreSQL content"
        );

        KnowledgeItem otherUserItem = new KnowledgeItem(
                otherUser,
                "Redis",
                null,
                "Redis content"
        );

        knowledgeItemRepository.saveAllAndFlush(
                List.of(
                        firstOwnedItem,
                        secondOwnedItem,
                        otherUserItem
                )
        );

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository.findByUserId(owner.getId());

        // Assert
        assertEquals(2, results.size());

        assertTrue(
                results.stream().allMatch(item ->
                        owner.getId().equals(item.getUser().getId())
                )
        );

        assertTrue(
                results.stream().anyMatch(item ->
                        firstOwnedItem.getId().equals(item.getId())
                )
        );

        assertTrue(
                results.stream().anyMatch(item ->
                        secondOwnedItem.getId().equals(item.getId())
                )
        );

        assertFalse(
                results.stream().anyMatch(item ->
                        otherUserItem.getId().equals(item.getId())
                )
        );
    }

    // Verifies that a user without knowledge items receives an empty list.
    @Test
    void shouldReturnEmptyListWhenUserHasNoKnowledgeItems() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Spring Boot",
                null,
                "Spring Boot content"
        );

        knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository.findByUserId(
                        otherUser.getId()
                );

        // Assert
        assertTrue(results.isEmpty());
    }

    // Verifies that an item cannot be retrieved using another user's ID.
    @Test
    void shouldNotReturnKnowledgeItemBelongingToAnotherUser() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Private Knowledge",
                null,
                "Private knowledge content"
        );

        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        // Act
        Optional<KnowledgeItem> result =
                knowledgeItemRepository.findByIdAndUserId(
                        savedItem.getId(),
                        otherUser.getId()
                );

        // Assert
        assertTrue(result.isEmpty());
    }

    // Verifies that a nonexistent knowledge item returns an empty result.
    @Test
    void shouldReturnEmptyWhenKnowledgeItemDoesNotExist() {

        // Act
        Optional<KnowledgeItem> result =
                knowledgeItemRepository.findByIdAndUserId(
                        Long.MAX_VALUE,
                        owner.getId()
                );

        // Assert
        assertTrue(result.isEmpty());
    }

    // Verifies that bulk retrieval excludes knowledge owned by other users.
    @Test
    void shouldReturnOnlyOwnedKnowledgeItemsFromRequestedIds() {

        // Arrange
        KnowledgeItem firstOwnedItem = new KnowledgeItem(
                owner,
                "Spring Boot",
                null,
                "Spring Boot content"
        );

        KnowledgeItem secondOwnedItem = new KnowledgeItem(
                owner,
                "PostgreSQL",
                null,
                "PostgreSQL content"
        );

        KnowledgeItem otherUserItem = new KnowledgeItem(
                otherUser,
                "Redis",
                null,
                "Redis content"
        );

        knowledgeItemRepository.saveAllAndFlush(
                List.of(
                        firstOwnedItem,
                        secondOwnedItem,
                        otherUserItem
                )
        );

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository.findByIdInAndUserId(
                        List.of(
                                firstOwnedItem.getId(),
                                secondOwnedItem.getId(),
                                otherUserItem.getId()
                        ),
                        owner.getId()
                );

        // Assert
        assertEquals(2, results.size());

        assertTrue(
                results.stream().allMatch(item ->
                        owner.getId().equals(item.getUser().getId())
                )
        );

        assertFalse(
                results.stream().anyMatch(item ->
                        otherUserItem.getId().equals(item.getId())
                )
        );
    }

    // Verifies that bulk retrieval returns nothing for another user's items.
    @Test
    void shouldReturnEmptyListWhenRequestedIdsBelongToAnotherUser() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Private Knowledge",
                null,
                "Private knowledge content"
        );

        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        // Act
        List<KnowledgeItem> results =
                knowledgeItemRepository.findByIdInAndUserId(
                        List.of(savedItem.getId()),
                        otherUser.getId()
                );

        // Assert
        assertTrue(results.isEmpty());
    }

    // Verifies that knowledge items cannot be constructed without an owner.
    @Test
    void shouldRejectKnowledgeItemWithoutOwner() {

        // Act and Assert
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new KnowledgeItem(
                        null,
                        "Unowned Knowledge",
                        null,
                        "Knowledge without an owner"
                )
        );

        assertEquals(
                "Knowledge item owner is required",
                exception.getMessage()
        );
    }

    // Verifies that PostgreSQL rejects an item without an owner.
    @Test
    void shouldRejectPersistenceOfKnowledgeItemWithoutOwner() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                owner,
                "Owned Knowledge",
                null,
                "Knowledge content"
        );

        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        // Act and Assert
        assertThrows(
                jakarta.persistence.PersistenceException.class,
                () -> entityManager.createNativeQuery(
                                """
                                UPDATE knowledge_items
                                SET user_id = NULL
                                WHERE id = :id
                                """
                        )
                        .setParameter("id", savedItem.getId())
                        .executeUpdate()
        );
    }
}