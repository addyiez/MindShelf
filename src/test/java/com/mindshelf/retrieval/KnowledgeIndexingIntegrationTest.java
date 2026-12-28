package com.mindshelf.retrieval;

import com.mindshelf.auth.User;
import com.mindshelf.knowledge.KnowledgeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.mindshelf.support.MockAiServices;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Verifies vector persistence, ownership isolation and transaction rollback.
@SpringBootTest
@ActiveProfiles({"test", "indexing-test"})
@MockAiServices
@Import(KnowledgeIndexingIntegrationTest.IndexingTestConfiguration.class)
class KnowledgeIndexingIntegrationTest {

    private static final int EMBEDDING_DIMENSIONS = 768;

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    private static final Long ITEM_ID = 1001L;
    private static final Long OTHER_ITEM_ID = 1002L;

    @Autowired
    private KnowledgeIndexingService knowledgeIndexingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    // Enables real vector indexing with mocked embeddings during tests.
    @TestConfiguration
    static class IndexingTestConfiguration {

        // Registers the real indexing service for integration testing.
        @Bean
        KnowledgeIndexingService knowledgeIndexingService(
                KnowledgeChunkService knowledgeChunkService,
                VectorStore vectorStore
        ) {

            return new KnowledgeIndexingService(
                    knowledgeChunkService,
                    vectorStore
            );
        }
    }

    // Prepares the test vector table and deterministic embeddings.
    @BeforeEach
    void setUp() {

        String databaseName = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals("mindshelf_test", databaseName);

        clearVectorTable();

        when(embeddingModel.dimensions())
                .thenReturn(EMBEDDING_DIMENSIONS);

        when(embeddingModel.embed(
                anyList(),
                any(),
                any()
        )).thenAnswer(invocation -> {

            List<Document> documents =
                    invocation.getArgument(0);

            List<float[]> embeddings = new ArrayList<>();

            for (Document document : documents) {

                float[] embedding =
                        new float[EMBEDDING_DIMENSIONS];

                embedding[0] = 1.0f;

                embeddings.add(embedding);
            }

            return embeddings;
        });
    }

    // Removes test vectors after each test.
    @AfterEach
    void tearDown() {

        clearVectorTable();
    }

    // Verifies that vectors are stored with ownership and correct dimensions.
    @Test
    void shouldStoreKnowledgeItemVectors() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        Integer dimensions = jdbcTemplate.queryForObject(
                """
                SELECT vector_dims(embedding)
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                Integer.class,
                USER_ID.toString(),
                ITEM_ID.toString()
        );

        assertEquals(EMBEDDING_DIMENSIONS, dimensions);
    }

    // Verifies that reindexing replaces existing vectors without duplicates.
    @Test
    void shouldReplaceExistingVectorsOnReindexing() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        knowledgeItem.setContent(
                "Spring Boot provides automatic configuration."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        String storedContent = jdbcTemplate.queryForObject(
                """
                SELECT content
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                String.class,
                USER_ID.toString(),
                ITEM_ID.toString()
        );

        assertEquals(
                "Spring Boot provides automatic configuration.",
                storedContent
        );
    }

    // Verifies that deletion preserves other items belonging to the same user.
    @Test
    void shouldDeleteOnlyTargetKnowledgeItemVectors() {

        KnowledgeItem firstItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem secondItem = createKnowledgeItem(
                USER_ID,
                OTHER_ITEM_ID,
                "PostgreSQL",
                "PostgreSQL is an open-source relational database."
        );

        knowledgeIndexingService.indexKnowledgeItem(firstItem);

        knowledgeIndexingService.indexKnowledgeItem(secondItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        assertEquals(1L, countVectors(USER_ID, OTHER_ITEM_ID));

        knowledgeIndexingService.deleteKnowledgeItemVectors(
                USER_ID,
                ITEM_ID
        );

        assertEquals(0L, countVectors(USER_ID, ITEM_ID));

        assertEquals(1L, countVectors(USER_ID, OTHER_ITEM_ID));
    }

    // Verifies that failed embedding generation restores existing vectors.
    @Test
    void shouldRollbackWhenEmbeddingGenerationFails() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        List<Map<String, Object>> originalVectors =
                findStoredVectors(USER_ID, ITEM_ID);

        knowledgeItem.setContent(
                "Updated Spring Boot content."
        );

        when(embeddingModel.embed(
                anyList(),
                any(),
                any()
        )).thenAnswer(invocation -> {

            // Confirms that deletion occurred inside the transaction.
            assertEquals(0L, countVectors(USER_ID, ITEM_ID));

            throw new RuntimeException(
                    "Simulated embedding generation failure"
            );
        });

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        assertEquals(
                originalVectors,
                findStoredVectors(USER_ID, ITEM_ID)
        );
    }

    // Verifies that ownership identifiers are stored as numeric JSON values.
    @Test
    void shouldStoreOwnershipMetadataAsNumericValues() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Security",
                "Spring Security provides authentication and authorization."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        Map<String, Object> metadata = jdbcTemplate.queryForMap(
                """
                SELECT
                    metadata->>'userId' AS user_id,
                    metadata->>'knowledgeItemId' AS item_id,
                    jsonb_typeof(metadata::jsonb->'userId') AS user_id_type,
                    jsonb_typeof(metadata::jsonb->'knowledgeItemId') AS item_id_type
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                USER_ID.toString(),
                ITEM_ID.toString()
        );

        assertEquals(
                USER_ID.toString(),
                metadata.get("user_id")
        );

        assertEquals(
                ITEM_ID.toString(),
                metadata.get("item_id")
        );

        assertEquals(
                "number",
                metadata.get("user_id_type")
        );

        assertEquals(
                "number",
                metadata.get("item_id_type")
        );
    }

    // Verifies that another user's vectors cannot be deleted using the wrong owner.
    @Test
    void shouldNotDeleteVectorsBelongingToAnotherUser() {

        KnowledgeItem firstItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem secondItem = createKnowledgeItem(
                OTHER_USER_ID,
                OTHER_ITEM_ID,
                "PostgreSQL",
                "PostgreSQL supports relational data storage."
        );

        knowledgeIndexingService.indexKnowledgeItem(firstItem);

        knowledgeIndexingService.indexKnowledgeItem(secondItem);

        List<Map<String, Object>> originalFirstUserVectors =
                findStoredVectors(USER_ID, ITEM_ID);

        List<Map<String, Object>> originalSecondUserVectors =
                findStoredVectors(OTHER_USER_ID, OTHER_ITEM_ID);

        assertFalse(originalFirstUserVectors.isEmpty());

        assertFalse(originalSecondUserVectors.isEmpty());

        knowledgeIndexingService.deleteKnowledgeItemVectors(
                OTHER_USER_ID,
                ITEM_ID
        );

        assertEquals(
                originalFirstUserVectors,
                findStoredVectors(USER_ID, ITEM_ID)
        );

        assertEquals(
                originalSecondUserVectors,
                findStoredVectors(OTHER_USER_ID, OTHER_ITEM_ID)
        );
    }

    // Verifies that reindexing one owner preserves another owner's vectors.
    @Test
    void shouldPreserveOtherUserVectorsDuringReindexing() {

        KnowledgeItem firstItem = createKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Original Spring Boot learning material."
        );

        KnowledgeItem secondItem = createKnowledgeItem(
                OTHER_USER_ID,
                ITEM_ID,
                "Spring Boot",
                "Another user's Spring Boot learning material."
        );

        knowledgeIndexingService.indexKnowledgeItem(firstItem);

        knowledgeIndexingService.indexKnowledgeItem(secondItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        assertEquals(1L, countVectors(OTHER_USER_ID, ITEM_ID));

        List<Map<String, Object>> originalSecondUserVectors =
                findStoredVectors(OTHER_USER_ID, ITEM_ID);

        firstItem.setContent(
                "Updated Spring Boot learning material."
        );

        knowledgeIndexingService.indexKnowledgeItem(firstItem);

        assertEquals(1L, countVectors(USER_ID, ITEM_ID));

        assertEquals(1L, countVectors(OTHER_USER_ID, ITEM_ID));

        String updatedContent = jdbcTemplate.queryForObject(
                """
                SELECT content
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                String.class,
                USER_ID.toString(),
                ITEM_ID.toString()
        );

        assertEquals(
                "Updated Spring Boot learning material.",
                updatedContent
        );

        assertEquals(
                originalSecondUserVectors,
                findStoredVectors(OTHER_USER_ID, ITEM_ID)
        );
    }

    // Creates a knowledge item with a simulated persisted owner.
    private KnowledgeItem createKnowledgeItem(
            Long userId,
            Long id,
            String title,
            String content
    ) {

        User owner = mock(User.class);

        when(owner.getId()).thenReturn(userId);

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                owner,
                title,
                "https://example.com",
                content
        );

        knowledgeItem.setId(id);

        return knowledgeItem;
    }

    // Counts vectors belonging to a specific user and knowledge item.
    private long countVectors(
            Long userId,
            Long knowledgeItemId
    ) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                Long.class,
                userId.toString(),
                knowledgeItemId.toString()
        );

        return count == null ? 0L : count;
    }

    // Retrieves stored vectors for ownership and rollback comparisons.
    private List<Map<String, Object>> findStoredVectors(
            Long userId,
            Long knowledgeItemId
    ) {

        return jdbcTemplate.queryForList(
                """
                SELECT id,
                       content,
                       metadata::text AS metadata,
                       embedding::text AS embedding
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                ORDER BY id
                """,
                userId.toString(),
                knowledgeItemId.toString()
        );
    }

    // Restricts vector cleanup to the dedicated test database.
    private void clearVectorTable() {

        String databaseName = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        if (!"mindshelf_test".equals(databaseName)) {

            throw new IllegalStateException(
                    "Vector cleanup is allowed only in mindshelf_test"
            );
        }

        jdbcTemplate.update("DELETE FROM vector_store_test");
    }
}