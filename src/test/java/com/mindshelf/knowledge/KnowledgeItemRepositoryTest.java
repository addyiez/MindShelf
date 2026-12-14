package com.mindshelf.knowledge;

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

    @Test
    void shouldSaveAndRetrieveKnowledgeItem() {

        // Arrange
        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot Guide",
                "https://example.com/spring-boot",
                "Learning Spring Boot and Spring Data JPA."
        );

        // Act
        KnowledgeItem savedItem = knowledgeItemRepository.saveAndFlush(item);

        Optional<KnowledgeItem> retrievedItem =
                knowledgeItemRepository.findById(savedItem.getId());

        // Assert
        assertTrue(retrievedItem.isPresent());

        KnowledgeItem result = retrievedItem.get();

        assertEquals("Spring Boot Guide", result.getTitle());
        assertEquals("https://example.com/spring-boot", result.getSourceUrl());
        assertEquals(KnowledgeItemStatus.PENDING, result.getStatus());
        assertNotNull(result.getCreatedAt());
        assertNotNull(result.getUpdatedAt());
    }
}
