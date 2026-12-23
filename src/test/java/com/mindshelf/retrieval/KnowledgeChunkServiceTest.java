package com.mindshelf.retrieval;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import com.mindshelf.knowledge.KnowledgeItem;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KnowledgeChunkServiceTest {

    private final KnowledgeChunkService knowledgeChunkService =
            new KnowledgeChunkService();

    @Test
    void shouldReturnSingleChunkForShortContent() {

        String content =
                "Spring Boot simplifies Java application development.";

        List<Document> chunks =
                knowledgeChunkService.chunkContent(content);

        assertEquals(1, chunks.size());
        assertEquals(content, chunks.getFirst().getText());
    }

    @Test
    void shouldSplitLongContentIntoMultipleChunks() {

        String content = (
                "Spring Boot provides automatic configuration. "
                        + "It simplifies Java application development. "
        ).repeat(200);

        List<Document> chunks =
                knowledgeChunkService.chunkContent(content);

        assertTrue(chunks.size() > 1);

        assertTrue(chunks.stream()
                .allMatch(chunk ->
                        chunk.getText() != null
                                && !chunk.getText().isBlank()));
    }

    @Test
    void shouldRejectNullContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent(null)
        );
    }

    @Test
    void shouldRejectEmptyContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent("")
        );
    }

    @Test
    void shouldRejectBlankContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent("   ")
        );
    }

    @Test
    void shouldEnrichChunkWithKnowledgeItemMetadata() {

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                "Spring Boot",
                "https://spring.io/projects/spring-boot",
                "Spring Boot simplifies Java development."
        );

        knowledgeItem.setId(1L);

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertEquals(1, chunks.size());

        Document chunk = chunks.getFirst();

        assertEquals(1L,
                chunk.getMetadata().get("knowledgeItemId"));

        assertEquals("Spring Boot",
                chunk.getMetadata().get("title"));

        assertEquals("https://spring.io/projects/spring-boot",
                chunk.getMetadata().get("sourceUrl"));

        assertEquals(0,
                chunk.getMetadata().get("chunkIndex"));

        assertEquals(1,
                chunk.getMetadata().get("totalChunks"));
    }

    @Test
    void shouldAssignSequentialChunkIndexes() {

        String content = (
                "Spring Boot provides automatic configuration. "
                        + "It simplifies Java application development. "
        ).repeat(200);

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                "Spring Boot Guide",
                "https://spring.io",
                content
        );

        knowledgeItem.setId(2L);

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertTrue(chunks.size() > 1);

        for (int index = 0; index < chunks.size(); index++) {

            Document chunk = chunks.get(index);

            assertEquals(index,
                    chunk.getMetadata().get("chunkIndex"));

            assertEquals(chunks.size(),
                    chunk.getMetadata().get("totalChunks"));

            assertEquals(2L,
                    chunk.getMetadata().get("knowledgeItemId"));

            assertEquals("Spring Boot Guide",
                    chunk.getMetadata().get("title"));
        }
    }

    @Test
    void shouldSupportKnowledgeItemWithoutSourceUrl() {

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                "Personal Note",
                null,
                "Learn about vector databases."
        );

        knowledgeItem.setId(3L);

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertFalse(chunks.isEmpty());

        assertFalse(chunks.getFirst()
                .getMetadata().containsKey("sourceUrl"));
    }

    @Test
    void shouldRejectNullKnowledgeItem() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(null)
        );
    }

    @Test
    void shouldRejectUnpersistedKnowledgeItem() {

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                "Spring Boot",
                "https://spring.io",
                "Spring Boot simplifies Java development."
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    @Test
    void shouldRejectKnowledgeItemWithBlankContent() {

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                "Empty Note",
                null,
                "   "
        );

        knowledgeItem.setId(4L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }
}