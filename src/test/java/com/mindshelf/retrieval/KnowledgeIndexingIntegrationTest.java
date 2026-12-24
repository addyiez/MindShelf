package com.mindshelf.retrieval;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles({"test", "indexing-test"})
@Import(KnowledgeIndexingIntegrationTest.IndexingTestConfiguration.class)
class KnowledgeIndexingIntegrationTest {

    private static final int EMBEDDING_DIMENSIONS = 768;

    @Autowired
    private KnowledgeIndexingService knowledgeIndexingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @TestConfiguration
    static class IndexingTestConfiguration {

        @Bean
        KnowledgeIndexingService knowledgeIndexingService(
                KnowledgeChunkService knowledgeChunkService,
                VectorStore vectorStore) {

            return new KnowledgeIndexingService(
                    knowledgeChunkService,
                    vectorStore
            );
        }
    }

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

    @AfterEach
    void tearDown() {
        clearVectorTable();
    }

    @Test
    void shouldStoreKnowledgeItemVectors() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                1001L,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(1001L));

        Integer dimensions = jdbcTemplate.queryForObject(
                """
                SELECT vector_dims(embedding)
                FROM vector_store_test
                WHERE metadata->>'knowledgeItemId' = ?
                """,
                Integer.class,
                "1001"
        );

        assertEquals(EMBEDDING_DIMENSIONS, dimensions);
    }

    @Test
    void shouldReplaceExistingVectorsOnReindexing() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                1001L,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(1001L));

        knowledgeItem.setContent(
                "Spring Boot provides automatic configuration."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(1001L));

        String storedContent = jdbcTemplate.queryForObject(
                """
                SELECT content
                FROM vector_store_test
                WHERE metadata->>'knowledgeItemId' = ?
                """,
                String.class,
                "1001"
        );

        assertEquals(
                "Spring Boot provides automatic configuration.",
                storedContent
        );
    }

    @Test
    void shouldDeleteOnlyTargetKnowledgeItemVectors() {

        KnowledgeItem firstItem = createKnowledgeItem(
                1001L,
                "Spring Boot",
                "Spring Boot simplifies Java development."
        );

        KnowledgeItem secondItem = createKnowledgeItem(
                1002L,
                "PostgreSQL",
                "PostgreSQL is an open-source relational database."
        );

        knowledgeIndexingService.indexKnowledgeItem(firstItem);
        knowledgeIndexingService.indexKnowledgeItem(secondItem);

        assertEquals(1L, countVectors(1001L));
        assertEquals(1L, countVectors(1002L));

        knowledgeIndexingService.deleteKnowledgeItemVectors(1001L);

        assertEquals(0L, countVectors(1001L));
        assertEquals(1L, countVectors(1002L));
    }

    @Test
    void shouldRollbackWhenEmbeddingGenerationFails() {

        KnowledgeItem knowledgeItem = createKnowledgeItem(
                1001L,
                "Spring Boot",
                "Spring Boot simplifies Java application development."
        );

        knowledgeIndexingService.indexKnowledgeItem(knowledgeItem);

        assertEquals(1L, countVectors(1001L));

        List<Map<String, Object>> originalVectors =
                findStoredVectors(1001L);

        knowledgeItem.setContent(
                "Updated Spring Boot content."
        );

        when(embeddingModel.embed(
                anyList(),
                any(),
                any()
        )).thenAnswer(invocation -> {

            // Confirm that old vectors were deleted
            // inside the active transaction.
            assertEquals(0L, countVectors(1001L));

            throw new RuntimeException(
                    "Simulated embedding generation failure"
            );
        });

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        assertEquals(1L, countVectors(1001L));

        assertEquals(
                originalVectors,
                findStoredVectors(1001L)
        );
    }

    private KnowledgeItem createKnowledgeItem(
            Long id,
            String title,
            String content) {

        KnowledgeItem knowledgeItem = new KnowledgeItem(
                title,
                "https://example.com",
                content
        );

        knowledgeItem.setId(id);

        return knowledgeItem;
    }

    private long countVectors(Long knowledgeItemId) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM vector_store_test
                WHERE metadata->>'knowledgeItemId' = ?
                """,
                Long.class,
                knowledgeItemId.toString()
        );

        return count == null ? 0L : count;
    }

    private List<Map<String, Object>> findStoredVectors(
            Long knowledgeItemId) {

        return jdbcTemplate.queryForList(
                """
                SELECT id,
                       content,
                       metadata::text AS metadata,
                       embedding::text AS embedding
                FROM vector_store_test
                WHERE metadata->>'knowledgeItemId' = ?
                ORDER BY id
                """,
                knowledgeItemId.toString()
        );
    }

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