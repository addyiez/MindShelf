package com.mindshelf.retrieval;

import com.mindshelf.auth.User;
import com.mindshelf.knowledge.KnowledgeItem;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies content chunking, metadata enrichment and ownership validation.
class KnowledgeChunkServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    private final KnowledgeChunkService knowledgeChunkService =
            new KnowledgeChunkService();

    // Verifies that short content produces a single chunk.
    @Test
    void shouldReturnSingleChunkForShortContent() {

        String content =
                "Spring Boot simplifies Java application development.";

        List<Document> chunks =
                knowledgeChunkService.chunkContent(content);

        assertEquals(1, chunks.size());

        assertEquals(content, chunks.getFirst().getText());
    }

    // Verifies that long content is split into multiple nonempty chunks.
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

    // Verifies that null content is rejected.
    @Test
    void shouldRejectNullContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent(null)
        );
    }

    // Verifies that empty content is rejected.
    @Test
    void shouldRejectEmptyContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent("")
        );
    }

    // Verifies that whitespace-only content is rejected.
    @Test
    void shouldRejectBlankContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkContent("   ")
        );
    }

    // Verifies that chunks contain knowledge item and owner metadata.
    @Test
    void shouldEnrichChunkWithKnowledgeItemMetadata() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot",
                "https://spring.io/projects/spring-boot",
                "Spring Boot simplifies Java development."
        );

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertEquals(1, chunks.size());

        Document chunk = chunks.getFirst();

        assertEquals(
                USER_ID,
                chunk.getMetadata().get("userId")
        );

        assertEquals(
                1L,
                chunk.getMetadata().get("knowledgeItemId")
        );

        assertEquals(
                "Spring Boot",
                chunk.getMetadata().get("title")
        );

        assertEquals(
                "https://spring.io/projects/spring-boot",
                chunk.getMetadata().get("sourceUrl")
        );

        assertEquals(
                0,
                chunk.getMetadata().get("chunkIndex")
        );

        assertEquals(
                1,
                chunk.getMetadata().get("totalChunks")
        );
    }

    // Verifies sequential chunk indexes and consistent ownership metadata.
    @Test
    void shouldAssignSequentialChunkIndexes() {

        String content = (
                "Spring Boot provides automatic configuration. "
                        + "It simplifies Java application development. "
        ).repeat(200);

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                2L,
                "Spring Boot Guide",
                "https://spring.io",
                content
        );

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertTrue(chunks.size() > 1);

        for (int index = 0; index < chunks.size(); index++) {

            Document chunk = chunks.get(index);

            assertEquals(
                    index,
                    chunk.getMetadata().get("chunkIndex")
            );

            assertEquals(
                    chunks.size(),
                    chunk.getMetadata().get("totalChunks")
            );

            assertEquals(
                    2L,
                    chunk.getMetadata().get("knowledgeItemId")
            );

            assertEquals(
                    USER_ID,
                    chunk.getMetadata().get("userId")
            );

            assertEquals(
                    "Spring Boot Guide",
                    chunk.getMetadata().get("title")
            );
        }
    }

    // Verifies that personal notes can be chunked without a source URL.
    @Test
    void shouldSupportKnowledgeItemWithoutSourceUrl() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                3L,
                "Personal Note",
                null,
                "Learn about vector databases."
        );

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertFalse(chunks.isEmpty());

        assertFalse(chunks.getFirst()
                .getMetadata().containsKey("sourceUrl"));

        assertEquals(
                USER_ID,
                chunks.getFirst().getMetadata().get("userId")
        );
    }

    // Verifies that null knowledge items are rejected.
    @Test
    void shouldRejectNullKnowledgeItem() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(null)
        );
    }

    // Verifies that knowledge items without an ID are rejected.
    @Test
    void shouldRejectUnpersistedKnowledgeItem() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                null,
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

    // Verifies that knowledge items with blank content are rejected.
    @Test
    void shouldRejectKnowledgeItemWithBlankContent() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                4L,
                "Empty Note",
                null,
                "   "
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    // Verifies that knowledge items without an owner are rejected.
    @Test
    void shouldRejectKnowledgeItemWithoutOwner() {

        KnowledgeItem knowledgeItem = mock(KnowledgeItem.class);

        when(knowledgeItem.getId()).thenReturn(1L);

        when(knowledgeItem.getUser()).thenReturn(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    // Verifies that owners without an ID are rejected.
    @Test
    void shouldRejectKnowledgeItemWithNullOwnerId() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                null,
                1L,
                "Spring Boot",
                null,
                "Spring Boot learning material."
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    // Verifies that an owner ID of zero is rejected.
    @Test
    void shouldRejectKnowledgeItemWithZeroOwnerId() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                0L,
                1L,
                "Spring Boot",
                null,
                "Spring Boot learning material."
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    // Verifies that negative owner IDs are rejected.
    @Test
    void shouldRejectKnowledgeItemWithNegativeOwnerId() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                -1L,
                1L,
                "Spring Boot",
                null,
                "Spring Boot learning material."
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeChunkService.chunkKnowledgeItem(
                        knowledgeItem
                )
        );
    }

    // Verifies that identical content retains separate user ownership.
    @Test
    void shouldPreserveOwnershipForDifferentUsers() {

        String content =
                "PostgreSQL supports vector similarity search.";

        KnowledgeItem firstItem = createKnowledgeItem(
                USER_ID,
                1L,
                "PostgreSQL",
                null,
                content
        );

        KnowledgeItem secondItem = createKnowledgeItem(
                OTHER_USER_ID,
                2L,
                "PostgreSQL",
                null,
                content
        );

        List<Document> firstChunks =
                knowledgeChunkService.chunkKnowledgeItem(firstItem);

        List<Document> secondChunks =
                knowledgeChunkService.chunkKnowledgeItem(secondItem);

        assertFalse(firstChunks.isEmpty());

        assertFalse(secondChunks.isEmpty());

        assertEquals(
                firstChunks.getFirst().getText(),
                secondChunks.getFirst().getText()
        );

        assertTrue(firstChunks.stream().allMatch(chunk ->
                USER_ID.equals(chunk.getMetadata().get("userId"))
        ));

        assertTrue(secondChunks.stream().allMatch(chunk ->
                OTHER_USER_ID.equals(chunk.getMetadata().get("userId"))
        ));

        assertEquals(
                1L,
                firstChunks.getFirst()
                        .getMetadata().get("knowledgeItemId")
        );

        assertEquals(
                2L,
                secondChunks.getFirst()
                        .getMetadata().get("knowledgeItemId")
        );
    }

    // Verifies that chunks do not expose sensitive user information.
    @Test
    void shouldNotIncludeSensitiveUserInformationInMetadata() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                1L,
                "Personal Note",
                null,
                "Learning about Spring Security."
        );

        List<Document> chunks =
                knowledgeChunkService.chunkKnowledgeItem(knowledgeItem);

        assertFalse(chunks.isEmpty());

        for (Document chunk : chunks) {

            assertEquals(
                    USER_ID,
                    chunk.getMetadata().get("userId")
            );

            assertFalse(chunk.getMetadata().containsKey("email"));

            assertFalse(chunk.getMetadata().containsKey("password"));

            assertFalse(chunk.getMetadata().containsKey("passwordHash"));

            assertFalse(chunk.getMetadata().containsKey("user"));

            assertFalse(chunk.getMetadata().containsKey("role"));
        }
    }

    // Creates a reusable knowledge item with a mocked owner.
    private KnowledgeItem createKnowledgeItem(
            Long userId,
            Long knowledgeItemId,
            String title,
            String sourceUrl,
            String content
    ) {

        User owner = mock(User.class);

        when(owner.getId()).thenReturn(userId);

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                owner,
                title,
                sourceUrl,
                content
        );

        knowledgeItem.setId(knowledgeItemId);

        return knowledgeItem;
    }
}