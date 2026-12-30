package com.mindshelf.retrieval;

import com.mindshelf.auth.AuthService;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import com.mindshelf.knowledge.KnowledgeItemRequestDto;
import com.mindshelf.rag.RagService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Verifies authenticated semantic search and cross-user vector isolation.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "indexing-test"})
@Import(KnowledgeSearchIsolationIntegrationTest.SearchTestConfiguration.class)
class KnowledgeSearchIsolationIntegrationTest {

    private static final String SEARCH_URL =
            "/api/v1/search";

    private static final String KNOWLEDGE_URL =
            "/api/v1/knowledge-items";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final String SOURCE_URL =
            "https://example.com/knowledge";

    private static final int EMBEDDING_DIMENSIONS = 768;

    private static final String SEARCH_QUERY =
            "Spring Boot architecture";

    private static final String EXACT_CONTENT =
            "EXACT_MATCH Spring Boot application architecture.";

    private static final String RELATED_CONTENT =
            "RELATED_MATCH Java backend application architecture.";

    private static final String UNRELATED_CONTENT =
            "UNRELATED_MATCH Docker container networking.";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AuthService authService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private VectorStore vectorStore;

    @MockitoBean
    private EmbeddingModel embeddingModel;

    @MockitoBean
    private RagService ragService;

    private final List<String> testEmails = new ArrayList<>();

    private final List<Long> testItemIds = new ArrayList<>();

    private final List<String> fixtureVectorIds = new ArrayList<>();

    private AuthResponseDto userA;

    private AuthResponseDto userB;

    // Enables real search and indexing services during integration tests.
    @TestConfiguration
    static class SearchTestConfiguration {

        // Registers the real semantic search service.
        @Bean
        KnowledgeSearchService knowledgeSearchService(
                VectorStore vectorStore,
                KnowledgeItemRepository knowledgeItemRepository
        ) {

            return new KnowledgeSearchService(
                    vectorStore,
                    knowledgeItemRepository
            );
        }

        // Registers the real knowledge indexing service.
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

    // Creates authenticated users and configures deterministic embeddings.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();
        testItemIds.clear();
        fixtureVectorIds.clear();

        configureEmbeddings();

        userA = registerUser("Search Isolation User A");

        userB = registerUser("Search Isolation User B");
    }

    // Removes only vectors, knowledge items and accounts created by the test.
    @AfterEach
    void tearDown() {

        assertTestDatabase();

        for (String vectorId : fixtureVectorIds) {

            jdbcTemplate.update("""
                    DELETE FROM vector_store_test
                    WHERE id::text = ?
                    """, vectorId);
        }

        for (Long itemId : testItemIds) {

            jdbcTemplate.update("""
                    DELETE FROM vector_store_test
                    WHERE metadata->>'knowledgeItemId' = ?
                    """, itemId.toString());
        }

        for (String email : testEmails) {

            jdbcTemplate.update("""
                    DELETE FROM vector_store_test
                    WHERE metadata->>'userId' IN (
                        SELECT id::text
                        FROM users
                        WHERE email = ?
                    )
                    """, email);

            jdbcTemplate.update("""
                    DELETE FROM knowledge_items
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, email);

            jdbcTemplate.update("""
                    DELETE FROM refresh_tokens
                    WHERE user_id IN (
                        SELECT id FROM users WHERE email = ?
                    )
                    """, email);

            jdbcTemplate.update("""
                    DELETE FROM users
                    WHERE email = ?
                    """, email);
        }

        fixtureVectorIds.clear();
        testItemIds.clear();
        testEmails.clear();
    }

    // Verifies that a user can search their own indexed knowledge.
    @Test
    void shouldReturnOwnedIndexedKnowledge()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Spring Boot Notes",
                EXACT_CONTENT
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId").value(itemId))
                .andExpect(jsonPath("$[0].title").value("Spring Boot Notes"))
                .andExpect(jsonPath("$[0].sourceUrl").value(SOURCE_URL))
                .andExpect(jsonPath("$[0].matchedContent").value(EXACT_CONTENT));

        assertTrue(
                countVectors(userA.user().id(), itemId) > 0
        );
    }

    // Verifies that another user's indexed knowledge is excluded.
    @Test
    void shouldNotReturnAnotherUsersIndexedKnowledge()
            throws Exception {

        Long foreignItemId = createItem(
                userB,
                "Private Spring Boot Notes",
                EXACT_CONTENT
        );

        assertTrue(
                countVectors(userB.user().id(), foreignItemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(foreignItemId));
    }

    // Verifies that identical content remains independently searchable.
    @Test
    void shouldIsolateIdenticalContentBelongingToDifferentUsers()
            throws Exception {

        Long firstItemId = createItem(
                userA,
                "User A Notes",
                EXACT_CONTENT
        );

        Long secondItemId = createItem(
                userB,
                "User B Notes",
                EXACT_CONTENT
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(firstItemId));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(secondItemId));
    }

    // Verifies that a higher-scoring foreign vector cannot override ownership.
    @Test
    void shouldExcludeHigherScoringForeignKnowledge()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Related Java Notes",
                RELATED_CONTENT
        );

        Long foreignItemId = createItem(
                userB,
                "Exact Spring Boot Notes",
                EXACT_CONTENT
        );

        JsonNode ownedResults = readResponse(
                performSearch(userA, SEARCH_QUERY, 1)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(1))
                        .andExpect(jsonPath("$[0].knowledgeItemId")
                                .value(ownedItemId))
        );

        JsonNode foreignResults = readResponse(
                performSearch(userB, SEARCH_QUERY, 1)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(1))
                        .andExpect(jsonPath("$[0].knowledgeItemId")
                                .value(foreignItemId))
        );

        double ownedScore = ownedResults.get(0)
                .get("similarityScore")
                .asDouble();

        double foreignScore = foreignResults.get(0)
                .get("similarityScore")
                .asDouble();

        assertTrue(foreignScore > ownedScore);
    }

    // Verifies that a user without indexed knowledge receives no results.
    @Test
    void shouldReturnEmptyResultsForUserWithoutKnowledge()
            throws Exception {

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that unrelated owned knowledge is excluded by similarity filtering.
    @Test
    void shouldExcludeKnowledgeBelowSimilarityThreshold()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Docker Networking",
                UNRELATED_CONTENT
        );

        assertTrue(
                countVectors(userA.user().id(), itemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that owned search results are ranked by similarity.
    @Test
    void shouldRankOwnedKnowledgeBySimilarity()
            throws Exception {

        Long relatedItemId = createItem(
                userA,
                "Related Notes",
                RELATED_CONTENT
        );

        Long exactItemId = createItem(
                userA,
                "Exact Notes",
                EXACT_CONTENT
        );

        createItem(
                userB,
                "Foreign Exact Notes",
                EXACT_CONTENT
        );

        JsonNode response = readResponse(
                performSearch(userA, SEARCH_QUERY, 5)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(2))
                        .andExpect(jsonPath("$[0].knowledgeItemId")
                                .value(exactItemId))
                        .andExpect(jsonPath("$[1].knowledgeItemId")
                                .value(relatedItemId))
        );

        assertTrue(
                response.get(0).get("similarityScore").asDouble()
                        > response.get(1).get("similarityScore").asDouble()
        );
    }

    // Verifies that the result limit applies only to authorized knowledge.
    @Test
    void shouldRespectTopKForOwnedKnowledge()
            throws Exception {

        createItem(
                userA,
                "Related Notes",
                RELATED_CONTENT
        );

        Long exactItemId = createItem(
                userA,
                "Exact Notes",
                EXACT_CONTENT
        );

        createItem(
                userB,
                "Foreign Exact Notes",
                EXACT_CONTENT
        );

        performSearch(userA, SEARCH_QUERY, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(exactItemId));
    }

    // Verifies that multiple matching chunks produce one knowledge result.
    @Test
    void shouldDeduplicateMatchingChunksOfSameKnowledgeItem()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Spring Boot Notes",
                RELATED_CONTENT
        );

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", itemId
                )
        );

        assertTrue(
                countVectors(userA.user().id(), itemId) >= 2
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(itemId))
                .andExpect(jsonPath("$[0].matchedContent")
                        .value(EXACT_CONTENT));
    }

    // Verifies that vectors without ownership metadata are excluded.
    @Test
    void shouldExcludeVectorsWithoutUserId()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Spring Boot Notes",
                UNRELATED_CONTENT
        );

        addVectorFixture(
                EXACT_CONTENT,
                Map.of("knowledgeItemId", itemId)
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that vectors without knowledge item identifiers are excluded.
    @Test
    void shouldExcludeVectorsWithoutKnowledgeItemId()
            throws Exception {

        addVectorFixture(
                EXACT_CONTENT,
                Map.of("userId", userA.user().id())
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that malformed knowledge item identifiers are excluded.
    @Test
    void shouldExcludeVectorsWithInvalidKnowledgeItemId()
            throws Exception {

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", "invalid-id"
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that nonpositive knowledge item identifiers are excluded.
    @Test
    void shouldExcludeVectorsWithNonPositiveKnowledgeItemId()
            throws Exception {

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", -1L
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that orphaned vectors cannot appear in search results.
    @Test
    void shouldExcludeVectorsReferencingMissingKnowledgeItems()
            throws Exception {

        Long missingItemId = Long.MAX_VALUE;

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM knowledge_items
                WHERE id = ?
                """, Long.class, missingItemId);

        assertEquals(0L, count);

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", missingItemId
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies relational ownership when vector metadata contains a false owner.
    @Test
    void shouldRejectForeignKnowledgeWithSpoofedVectorOwner()
            throws Exception {

        Long foreignItemId = createItem(
                userB,
                "Private Spring Boot Notes",
                EXACT_CONTENT
        );

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", foreignItemId
                )
        );

        assertTrue(
                countVectors(userA.user().id(), foreignItemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(foreignItemId));
    }

    // Verifies that foreign vector ownership cannot expose an owned item.
    @Test
    void shouldExcludeVectorsWithMismatchedOwnerMetadata()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Private Java Notes",
                UNRELATED_CONTENT
        );

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userB.user().id(),
                        "knowledgeItemId", ownedItemId
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that pending knowledge is excluded despite matching vectors.
    @Test
    void shouldExcludeKnowledgeWithPendingIndexingStatus()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Pending Notes",
                EXACT_CONTENT
        );

        updateIndexingStatus(itemId, "PENDING");

        assertTrue(
                countVectors(userA.user().id(), itemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that failed knowledge indexing prevents search visibility.
    @Test
    void shouldExcludeKnowledgeWithFailedIndexingStatus()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Failed Notes",
                EXACT_CONTENT
        );

        updateIndexingStatus(itemId, "FAILED");

        assertTrue(
                countVectors(userA.user().id(), itemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // Verifies that relational fields override untrusted vector metadata.
    @Test
    void shouldUseRelationalTitleAndSourceUrl()
            throws Exception {

        Long itemId = createItem(
                userA,
                "Actual Knowledge Title",
                UNRELATED_CONTENT
        );

        addVectorFixture(
                EXACT_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", itemId,
                        "title", "Incorrect Metadata Title",
                        "sourceUrl", "https://example.com/incorrect"
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(itemId))
                .andExpect(jsonPath("$[0].title")
                        .value("Actual Knowledge Title"))
                .andExpect(jsonPath("$[0].sourceUrl")
                        .value(SOURCE_URL));
    }

    // Verifies that reindexing updates owned vectors without modifying foreign vectors.
    @Test
    void shouldPreserveOtherUsersVectorsDuringReindexing()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Original Notes",
                EXACT_CONTENT
        );

        Long foreignItemId = createItem(
                userB,
                "Foreign Notes",
                EXACT_CONTENT
        );

        List<Map<String, Object>> originalForeignVectors =
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                );

        assertFalse(originalForeignVectors.isEmpty());

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Updated Notes",
                        SOURCE_URL,
                        UNRELATED_CONTENT
                );

        mockMvc.perform(
                        authenticated(
                                put(KNOWLEDGE_URL + "/{id}", ownedItemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexingStatus")
                        .value("COMPLETED"));

        assertEquals(
                originalForeignVectors,
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                )
        );

        assertTrue(
                countVectors(userA.user().id(), ownedItemId) > 0
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(foreignItemId));
    }

    // Verifies that deleting owned knowledge preserves foreign vectors.
    @Test
    void shouldPreserveOtherUsersVectorsDuringDeletion()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Owned Notes",
                EXACT_CONTENT
        );

        Long foreignItemId = createItem(
                userB,
                "Foreign Notes",
                EXACT_CONTENT
        );

        List<Map<String, Object>> originalForeignVectors =
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                );

        assertFalse(originalForeignVectors.isEmpty());

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", ownedItemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        assertEquals(
                0L,
                countVectors(userA.user().id(), ownedItemId)
        );

        assertEquals(
                originalForeignVectors,
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                )
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        performSearch(userB, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(foreignItemId));
    }

    // Verifies that unauthorized deletion cannot remove foreign vectors.
    @Test
    void shouldPreserveForeignVectorsDuringUnauthorizedDeletion()
            throws Exception {

        Long foreignItemId = createItem(
                userB,
                "Private Notes",
                EXACT_CONTENT
        );

        List<Map<String, Object>> originalVectors =
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                );

        assertFalse(originalVectors.isEmpty());

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", foreignItemId),
                                userA
                        )
                )
                .andExpect(status().isNotFound());

        assertEquals(
                originalVectors,
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                )
        );
    }

    // Verifies that unauthorized updates cannot modify foreign vectors.
    @Test
    void shouldPreserveForeignVectorsDuringUnauthorizedUpdate()
            throws Exception {

        Long foreignItemId = createItem(
                userB,
                "Private Notes",
                EXACT_CONTENT
        );

        List<Map<String, Object>> originalVectors =
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                );

        assertFalse(originalVectors.isEmpty());

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Unauthorized Notes",
                        SOURCE_URL,
                        UNRELATED_CONTENT
                );

        mockMvc.perform(
                        authenticated(
                                put(KNOWLEDGE_URL + "/{id}", foreignItemId),
                                userA
                        )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isNotFound());

        assertEquals(
                originalVectors,
                findStoredVectors(
                        userB.user().id(),
                        foreignItemId
                )
        );
    }

    // Verifies that client-supplied user IDs cannot override search ownership.
    @Test
    void shouldIgnoreClientSuppliedUserIdDuringSearch()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Owned Notes",
                EXACT_CONTENT
        );

        createItem(
                userB,
                "Foreign Notes",
                EXACT_CONTENT
        );

        Map<String, Object> request = Map.of(
                "query", SEARCH_QUERY,
                "topK", 5,
                "userId", userB.user().id()
        );

        mockMvc.perform(
                        authenticated(post(SEARCH_URL), userA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(ownedItemId));
    }

    // Verifies that query parameters cannot override authenticated search identity.
    @Test
    void shouldIgnoreClientSuppliedUserIdQueryParameter()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                "Owned Notes",
                EXACT_CONTENT
        );

        createItem(
                userB,
                "Foreign Notes",
                EXACT_CONTENT
        );

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        SEARCH_QUERY,
                        5
                );

        mockMvc.perform(
                        authenticated(post(SEARCH_URL), userA)
                                .param(
                                        "userId",
                                        userB.user().id().toString()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].knowledgeItemId")
                        .value(ownedItemId));
    }

    // Verifies that unauthenticated search cannot generate embeddings.
    @Test
    void shouldRejectUnauthenticatedSearchBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        SEARCH_QUERY,
                        5
                );

        mockMvc.perform(
                        post(SEARCH_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that tampered JWTs cannot trigger semantic search.
    @Test
    void shouldRejectTamperedAccessTokenBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        SEARCH_QUERY,
                        5
                );

        String tamperedToken = tamperTokenSignature(
                userA.accessToken()
        );

        mockMvc.perform(
                        post(SEARCH_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + tamperedToken
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that refresh tokens cannot authenticate semantic search.
    @Test
    void shouldRejectRefreshTokenBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        SEARCH_QUERY,
                        5
                );

        mockMvc.perform(
                        post(SEARCH_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + userA.refreshToken()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that blank search queries are rejected before embedding.
    @Test
    void shouldRejectBlankQueryBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        performSearch(userA, " ", 5)
                .andExpect(status().isBadRequest());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that oversized search queries are rejected before embedding.
    @Test
    void shouldRejectOversizedQueryBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        performSearch(userA, "a".repeat(1001), 5)
                .andExpect(status().isBadRequest());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that invalid lower result limits are rejected before embedding.
    @Test
    void shouldRejectTopKBelowMinimumBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        performSearch(userA, SEARCH_QUERY, 0)
                .andExpect(status().isBadRequest());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that excessive result limits are rejected before embedding.
    @Test
    void shouldRejectTopKAboveMaximumBeforeEmbedding()
            throws Exception {

        clearInvocations(embeddingModel);

        performSearch(userA, SEARCH_QUERY, 21)
                .andExpect(status().isBadRequest());

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that search responses do not expose internal ownership details.
    @Test
    void shouldNotExposeOwnershipMetadataInSearchResponse()
            throws Exception {

        createItem(
                userA,
                "Owned Notes",
                EXACT_CONTENT
        );

        performSearch(userA, SEARCH_QUERY, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andExpect(jsonPath("$[0].user").doesNotExist())
                .andExpect(jsonPath("$[0].metadata").doesNotExist())
                .andExpect(jsonPath("$[0].embedding").doesNotExist())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    // Configures deterministic query and document embedding generation.
    private void configureEmbeddings() {

        when(embeddingModel.dimensions())
                .thenReturn(EMBEDDING_DIMENSIONS);

        when(embeddingModel.embed(anyString()))
                .thenAnswer(invocation ->
                        createEmbedding(invocation.getArgument(0))
                );

        when(embeddingModel.embed(any(Document.class)))
                .thenAnswer(invocation -> {

                    Document document = invocation.getArgument(0);

                    return createEmbedding(document.getText());
                });

        when(embeddingModel.embed(
                anyList(),
                any(),
                any()
        )).thenAnswer(invocation -> {

            List<Document> documents =
                    invocation.getArgument(0);

            List<float[]> embeddings = new ArrayList<>();

            for (Document document : documents) {

                embeddings.add(
                        createEmbedding(document.getText())
                );
            }

            return embeddings;
        });
    }

    // Creates predictable vectors for exact, related and unrelated content.
    private float[] createEmbedding(String text) {

        float[] embedding =
                new float[EMBEDDING_DIMENSIONS];

        if (text.contains("UNRELATED_MATCH")) {

            embedding[1] = 1.0f;

        } else if (text.contains("RELATED_MATCH")) {

            embedding[0] = 0.8f;
            embedding[1] = 0.6f;

        } else {

            embedding[0] = 1.0f;
        }

        return embedding;
    }

    // Registers and tracks an independent test account.
    private AuthResponseDto registerUser(String name) {

        String email = "search-isolation-"
                + UUID.randomUUID()
                + "@example.com";

        testEmails.add(email);

        return authService.register(
                new RegisterRequestDto(
                        name,
                        email,
                        PASSWORD
                )
        );
    }

    // Creates and indexes knowledge through the authenticated HTTP endpoint.
    private Long createItem(
            AuthResponseDto authentication,
            String title,
            String content
    ) throws Exception {

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        title,
                        SOURCE_URL,
                        content
                );

        JsonNode response = readResponse(
                mockMvc.perform(
                                authenticated(
                                        post(KNOWLEDGE_URL),
                                        authentication
                                )
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(request))
                        )
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.id").isNumber())
        );

        Long itemId = response.get("id").asLong();

        testItemIds.add(itemId);

        assertEquals(
                "COMPLETED",
                response.get("indexingStatus").asText()
        );

        assertTrue(
                countVectors(
                        authentication.user().id(),
                        itemId
                ) > 0
        );

        return itemId;
    }

    // Inserts a controlled vector fixture with custom metadata.
    private void addVectorFixture(
            String content,
            Map<String, Object> metadata
    ) {

        String vectorId = UUID.randomUUID().toString();

        fixtureVectorIds.add(vectorId);

        Document document = Document.builder()
                .id(vectorId)
                .text(content)
                .metadata(metadata)
                .build();

        vectorStore.add(List.of(document));

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM vector_store_test
                WHERE id::text = ?
                """, Long.class, vectorId);

        assertEquals(1L, count);
    }

    // Updates indexing status to simulate incomplete knowledge processing.
    private void updateIndexingStatus(
            Long itemId,
            String indexingStatus
    ) {

        assertTrue(testItemIds.contains(itemId));

        int updatedRows = jdbcTemplate.update("""
                UPDATE knowledge_items
                SET indexing_status = ?
                WHERE id = ?
                """, indexingStatus, itemId);

        assertEquals(1, updatedRows);
    }

    // Sends an authenticated semantic search request.
    private ResultActions performSearch(
            AuthResponseDto authentication,
            String query,
            Integer topK
    ) throws Exception {

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        query,
                        topK
                );

        return mockMvc.perform(
                authenticated(post(SEARCH_URL), authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
        );
    }

    // Attaches a real JWT access token to an HTTP request.
    private MockHttpServletRequestBuilder authenticated(
            MockHttpServletRequestBuilder request,
            AuthResponseDto authentication
    ) {

        return request.header(
                "Authorization",
                "Bearer " + authentication.accessToken()
        );
    }

    // Converts an HTTP response into a JSON tree.
    private JsonNode readResponse(ResultActions result)
            throws Exception {

        return objectMapper.readTree(
                result.andReturn()
                        .getResponse()
                        .getContentAsString()
        );
    }

    // Counts vectors belonging to a specific owner and knowledge item.
    private long countVectors(
            Long userId,
            Long itemId
    ) {

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                Long.class,
                userId.toString(),
                itemId.toString()
        );

        return count == null ? 0L : count;
    }

    // Retrieves stored vectors for cross-user integrity comparisons.
    private List<Map<String, Object>> findStoredVectors(
            Long userId,
            Long itemId
    ) {

        return jdbcTemplate.queryForList("""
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
                itemId.toString()
        );
    }

    // Modifies a JWT signature to simulate an invalid access token.
    private String tamperTokenSignature(String token) {

        String[] parts = token.split("\\.");

        assertEquals(3, parts.length);

        char replacement =
                parts[2].charAt(0) == 'A' ? 'B' : 'A';

        parts[2] = replacement + parts[2].substring(1);

        return String.join(".", parts);
    }

    // Verifies that integration tests use the dedicated test database.
    private void assertTestDatabase() {

        String database = jdbcTemplate.queryForObject(
                "SELECT current_database()",
                String.class
        );

        assertEquals(
                TEST_DATABASE,
                database,
                "Search isolation tests must use mindshelf_test"
        );
    }
}