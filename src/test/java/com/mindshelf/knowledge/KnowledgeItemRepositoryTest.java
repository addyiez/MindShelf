package com.mindshelf.knowledge;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class KnowledgeItemRepositoryTest {

    @Autowired
    private KnowledgeItemRepository knowledgeItemRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void shouldSaveAndRetrieveKnowledgeItem() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot Guide",
                "https://example.com/spring-boot",
                "Learning Spring Boot and Spring Data JPA."
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        Optional<KnowledgeItem> retrievedItem =
                knowledgeItemRepository.findById(savedItem.getId());

        // Assert
        assertTrue(retrievedItem.isPresent());

        KnowledgeItem result = retrievedItem.get();

        assertEquals("Spring Boot Guide", result.getTitle());
        assertEquals(
                "https://example.com/spring-boot",
                result.getSourceUrl()
        );
        assertEquals(
                "Learning Spring Boot and Spring Data JPA.",
                result.getContent()
        );
        assertEquals(KnowledgeItemStatus.PENDING, result.getStatus());
        assertNotNull(result.getCreatedAt());
        assertNotNull(result.getUpdatedAt());
    }

    @Test
    void shouldSaveAndRetrieveLongContent() {

        // Arrange
        String longContent =
                "Spring Boot simplifies Java application development. "
                        .repeat(100);

        KnowledgeItem item = new KnowledgeItem(
                "Detailed Spring Boot Documentation",
                "https://example.com/spring-boot",
                longContent
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        KnowledgeItem result = knowledgeItemRepository
                .findById(savedItem.getId())
                .orElseThrow();

        // Assert
        assertTrue(result.getContent().length() > 255);
        assertEquals(longContent, result.getContent());
    }

    @Test
    void shouldSaveAndRetrieveLongSummary() {

        // Arrange
        String longSummary =
                "Spring Boot provides production-ready features. "
                        .repeat(50);

        KnowledgeItem item = new KnowledgeItem(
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
                .findById(savedItem.getId())
                .orElseThrow();

        // Assert
        assertTrue(result.getSummary().length() > 255);
        assertEquals(longSummary, result.getSummary());
        assertEquals(
                KnowledgeItemStatus.COMPLETED,
                result.getStatus()
        );
    }

    @Test
    void shouldPreserveUnicodeCharacters() {

        // Arrange
        String content =
                "If you\u2019re learning Spring Boot \u2014 "
                        + "OpenJDK\u2122 and Apache Tomcat\u00AE "
                        + "are useful technologies.";

        KnowledgeItem item = new KnowledgeItem(
                "Unicode Content Test",
                "https://example.com/unicode",
                content
        );

        // Act
        KnowledgeItem savedItem =
                knowledgeItemRepository.saveAndFlush(item);

        entityManager.clear();

        KnowledgeItem result = knowledgeItemRepository
                .findById(savedItem.getId())
                .orElseThrow();

        // Assert
        assertEquals(content, result.getContent());
    }
}
