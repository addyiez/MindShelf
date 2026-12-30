package com.mindshelf.rag;

import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.auth.AuthService;
import com.mindshelf.auth.dto.AuthResponseDto;
import com.mindshelf.auth.dto.RegisterRequestDto;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import com.mindshelf.knowledge.KnowledgeItemRequestDto;
import com.mindshelf.retrieval.KnowledgeChunkService;
import com.mindshelf.retrieval.KnowledgeIndexingService;
import com.mindshelf.retrieval.KnowledgeSearchService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

// Verifies user isolation throughout the RAG retrieval and generation pipeline.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "indexing-test"})
@Import(RagIsolationIntegrationTest.RagTestConfiguration.class)
class RagIsolationIntegrationTest {

    private static final String ASK_URL =
            "/api/v1/ask";

    private static final String KNOWLEDGE_URL =
            "/api/v1/knowledge-items";

    private static final String TEST_DATABASE =
            "mindshelf_test";

    private static final String PASSWORD =
            "MindShelf@123";

    private static final int EMBEDDING_DIMENSIONS = 768;

    private static final String QUESTION =
            "Explain my saved architecture notes";

    private static final String USER_A_TITLE =
            "User A Private Architecture Notes";

    private static final String USER_B_TITLE =
            "User B Private Architecture Notes";

    private static final String USER_A_CONTENT =
            "EXACT_MATCH ALPHA_PRIVATE_CONTEXT Spring Boot architecture.";

    private static final String USER_B_CONTENT =
            "EXACT_MATCH BRAVO_PRIVATE_CONTEXT PostgreSQL architecture.";

    private static final String USER_A_URL =
            "https://example.com/alpha-private";

    private static final String USER_B_URL =
            "https://example.com/bravo-private";

    private static final String FALLBACK_ANSWER =
            "I couldn't find relevant information in your saved "
                    + "knowledge to answer this question.";

    private static final String CONTEXT_START =
            "--- BEGIN KNOWLEDGE CONTEXT ---";

    private static final String CONTEXT_END =
            "--- END KNOWLEDGE CONTEXT ---";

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
    private AiTextGenerator aiTextGenerator;

    private final List<String> testEmails =
            new ArrayList<>();

    private final List<Long> testItemIds =
            new ArrayList<>();

    private final List<String> fixtureVectorIds =
            new ArrayList<>();

    private AuthResponseDto userA;

    private AuthResponseDto userB;

    // Enables real retrieval, indexing and RAG services during testing.
    @TestConfiguration
    static class RagTestConfiguration {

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

        // Registers the real vector indexing service.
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

        // Registers the real RAG orchestration service.
        @Bean
        RagService ragService(
                KnowledgeSearchService knowledgeSearchService,
                RagPromptService ragPromptService,
                AiTextGenerator aiTextGenerator
        ) {

            return new RagService(
                    knowledgeSearchService,
                    ragPromptService,
                    aiTextGenerator
            );
        }
    }

    // Creates independent users and configures predictable AI behaviour.
    @BeforeEach
    void setUp() {

        assertTestDatabase();

        testEmails.clear();
        testItemIds.clear();
        fixtureVectorIds.clear();

        configureEmbeddings();

        configureTextGeneration();

        userA = registerUser("RAG Isolation User A");

        userB = registerUser("RAG Isolation User B");
    }

    // Removes only vector fixtures and accounts created by the current test.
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

    // Verifies that owned knowledge reaches the RAG prompt and response.
    @Test
    void shouldGenerateAnswerUsingOwnedKnowledge()
            throws Exception {

        Long itemId = createUserAItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(true))
                .andExpect(jsonPath("$.question").value(QUESTION))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(itemId))
                .andExpect(jsonPath("$.sources[0].title")
                        .value(USER_A_TITLE))
                .andExpect(jsonPath("$.sources[0].sourceUrl")
                        .value(USER_A_URL))
                .andExpect(jsonPath("$.answer")
                        .value(org.hamcrest.Matchers.containsString(
                                "ALPHA_PRIVATE_CONTEXT"
                        )));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));
        assertTrue(prompt.contains(USER_A_TITLE));
        assertTrue(prompt.contains(QUESTION));
    }

    // Verifies that foreign knowledge never reaches the generation prompt.
    @Test
    void shouldExcludeForeignKnowledgeFromPrompt()
            throws Exception {

        Long ownedItemId = createUserAItem();

        createUserBItem();

        clearAiInteractions();

        JsonNode response = readResponse(
                performAsk(userA, QUESTION, 5)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.contextFound").value(true))
                        .andExpect(jsonPath("$.sources.length()").value(1))
                        .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                                .value(ownedItemId))
        );

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertNoUserBData(prompt);

        assertNoUserBData(response.toString());
    }

    // Verifies that both users receive independent prompts and sources.
    @Test
    void shouldGenerateIndependentAnswersForDifferentUsers()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createUserBItem();

        clearAiInteractions();

        JsonNode firstResponse = readResponse(
                performAsk(userA, QUESTION, 5)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.contextFound").value(true))
                        .andExpect(jsonPath("$.sources.length()").value(1))
                        .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                                .value(firstItemId))
        );

        JsonNode secondResponse = readResponse(
                performAsk(userB, QUESTION, 5)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.contextFound").value(true))
                        .andExpect(jsonPath("$.sources.length()").value(1))
                        .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                                .value(secondItemId))
        );

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(aiTextGenerator, times(2))
                .generateText(captor.capture());

        List<String> prompts = captor.getAllValues();

        assertTrue(prompts.get(0).contains(USER_A_CONTENT));

        assertNoUserBData(prompts.get(0));

        assertTrue(prompts.get(1).contains(USER_B_CONTENT));

        assertNoUserAData(prompts.get(1));

        assertNoUserBData(firstResponse.toString());

        assertNoUserAData(secondResponse.toString());

        assertNotEquals(
                firstResponse.get("answer").asText(),
                secondResponse.get("answer").asText()
        );
    }

    // Verifies that a user cannot reuse another user's available context.
    @Test
    void shouldNotReuseContextFromPreviousUser()
            throws Exception {

        createUserAItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(true));

        assertTrue(
                captureGeneratedPrompt().contains(USER_A_CONTENT)
        );

        clearAiInteractions();

        assertFallback(
                performAsk(userB, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that foreign-only knowledge cannot trigger AI generation.
    @Test
    void shouldReturnFallbackWhenOnlyForeignKnowledgeMatches()
            throws Exception {

        createUserBItem();

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that empty knowledge libraries skip answer generation.
    @Test
    void shouldReturnFallbackForEmptyKnowledgeLibrary()
            throws Exception {

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that unrelated owned knowledge is excluded from RAG context.
    @Test
    void shouldReturnFallbackForUnrelatedOwnedKnowledge()
            throws Exception {

        createItem(
                userA,
                USER_A_TITLE,
                USER_A_URL,
                "UNRELATED_MATCH ALPHA_PRIVATE_CONTEXT Cooking recipes."
        );

        createUserBItem();

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that identical content remains associated with its actual owner.
    @Test
    void shouldIsolateSourcesContainingIdenticalContent()
            throws Exception {

        String sharedContent =
                "EXACT_MATCH Shared Spring Boot documentation.";

        Long firstItemId = createItem(
                userA,
                USER_A_TITLE,
                USER_A_URL,
                sharedContent
        );

        Long secondItemId = createItem(
                userB,
                USER_B_TITLE,
                USER_B_URL,
                sharedContent
        );

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(firstItemId));

        performAsk(userB, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(secondItemId));

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(aiTextGenerator, times(2))
                .generateText(captor.capture());

        assertTrue(
                captor.getAllValues().get(0).contains(USER_A_TITLE)
        );

        assertNoUserBData(captor.getAllValues().get(0));

        assertTrue(
                captor.getAllValues().get(1).contains(USER_B_TITLE)
        );

        assertNoUserAData(captor.getAllValues().get(1));
    }

    // Verifies that higher-scoring foreign knowledge cannot enter the prompt.
    @Test
    void shouldExcludeHigherScoringForeignContext()
            throws Exception {

        Long ownedItemId = createItem(
                userA,
                USER_A_TITLE,
                USER_A_URL,
                "RELATED_MATCH ALPHA_PRIVATE_CONTEXT Java architecture."
        );

        createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(true))
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(ownedItemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains("ALPHA_PRIVATE_CONTEXT"));

        assertNoUserBData(prompt);
    }

    // Verifies that topK limits the authorized context included in the prompt.
    @Test
    void shouldRespectTopKForOwnedContext()
            throws Exception {

        Long exactItemId = createUserAItem();

        createItem(
                userA,
                "Secondary Owned Notes",
                USER_A_URL,
                "RELATED_MATCH SECONDARY_PRIVATE_CONTEXT Java services."
        );

        createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(exactItemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertFalse(prompt.contains("SECONDARY_PRIVATE_CONTEXT"));

        assertNoUserBData(prompt);
    }

    // Verifies that multiple authorized sources can enter the same prompt.
    @Test
    void shouldIncludeMultipleOwnedSourcesWithoutForeignContext()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createItem(
                userA,
                "Secondary Owned Notes",
                USER_A_URL,
                "RELATED_MATCH SECONDARY_PRIVATE_CONTEXT Java services."
        );

        createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(2))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(firstItemId))
                .andExpect(jsonPath("$.sources[1].knowledgeItemId")
                        .value(secondItemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertTrue(prompt.contains("SECONDARY_PRIVATE_CONTEXT"));

        assertTrue(prompt.contains("[Source 1]"));

        assertTrue(prompt.contains("[Source 2]"));

        assertNoUserBData(prompt);
    }

    // Verifies that duplicate vector chunks do not duplicate source citations.
    @Test
    void shouldDeduplicateSourcesFromMultipleChunks()
            throws Exception {

        Long itemId = createUserAItem();

        addVectorFixture(
                "RELATED_MATCH SECONDARY_CHUNK Spring Boot services.",
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", itemId
                )
        );

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(itemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertFalse(prompt.contains("SECONDARY_CHUNK"));
    }

    // Verifies relational ownership when vector metadata claims a false owner.
    @Test
    void shouldRejectForeignContextWithSpoofedVectorOwner()
            throws Exception {

        Long foreignItemId = createUserBItem();

        addVectorFixture(
                USER_B_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", foreignItemId
                )
        );

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that corrupted foreign vectors cannot contaminate owned context.
    @Test
    void shouldPreserveOwnedContextWhenForeignVectorOwnerIsSpoofed()
            throws Exception {

        Long ownedItemId = createUserAItem();

        Long foreignItemId = createUserBItem();

        addVectorFixture(
                USER_B_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", foreignItemId
                )
        );

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(ownedItemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertNoUserBData(prompt);
    }

    // Verifies that vectors without ownership metadata cannot enter RAG context.
    @Test
    void shouldExcludeContextWithoutVectorOwner()
            throws Exception {

        Long itemId = createUserBItem();

        addVectorFixture(
                USER_B_CONTENT,
                Map.of("knowledgeItemId", itemId)
        );

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that orphaned vector content cannot reach AI generation.
    @Test
    void shouldExcludeContextReferencingMissingKnowledge()
            throws Exception {

        Long missingItemId = Long.MAX_VALUE;

        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM knowledge_items
                WHERE id = ?
                """, Long.class, missingItemId);

        assertEquals(0L, count);

        addVectorFixture(
                USER_B_CONTENT,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", missingItemId
                )
        );

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that pending knowledge cannot enter the generation prompt.
    @Test
    void shouldExcludePendingKnowledgeFromContext()
            throws Exception {

        Long itemId = createUserAItem();

        updateIndexingStatus(itemId, "PENDING");

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that failed indexing prevents knowledge from entering RAG context.
    @Test
    void shouldExcludeFailedKnowledgeFromContext()
            throws Exception {

        Long itemId = createUserAItem();

        updateIndexingStatus(itemId, "FAILED");

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);
    }

    // Verifies that deleted knowledge cannot appear in later answers.
    @Test
    void shouldExcludeDeletedKnowledgeFromSubsequentAnswers()
            throws Exception {

        Long ownedItemId = createUserAItem();

        Long foreignItemId = createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(true));

        mockMvc.perform(
                        authenticated(
                                delete(KNOWLEDGE_URL + "/{id}", ownedItemId),
                                userA
                        )
                )
                .andExpect(status().isNoContent());

        clearAiInteractions();

        assertFallback(
                performAsk(userA, QUESTION, 5)
        );

        verifyNoInteractions(aiTextGenerator);

        performAsk(userB, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(foreignItemId));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_B_CONTENT));

        assertNoUserAData(prompt);
    }

    // Verifies that updated knowledge replaces stale RAG context.
    @Test
    void shouldUseUpdatedKnowledgeInSubsequentAnswers()
            throws Exception {

        Long ownedItemId = createUserAItem();

        createUserBItem();

        String updatedContent =
                "EXACT_MATCH UPDATED_PRIVATE_CONTEXT Spring AI architecture.";

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        "Updated Architecture Notes",
                        USER_A_URL,
                        updatedContent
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

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(ownedItemId))
                .andExpect(jsonPath("$.sources[0].title")
                        .value("Updated Architecture Notes"));

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(updatedContent));

        assertFalse(prompt.contains("ALPHA_PRIVATE_CONTEXT"));

        assertNoUserBData(prompt);
    }

    // Verifies that request body user IDs cannot override authenticated identity.
    @Test
    void shouldIgnoreClientSuppliedUserIdDuringRagRequest()
            throws Exception {

        Long ownedItemId = createUserAItem();

        createUserBItem();

        clearAiInteractions();

        Map<String, Object> request = Map.of(
                "question", QUESTION,
                "topK", 5,
                "userId", userB.user().id()
        );

        mockMvc.perform(
                        authenticated(post(ASK_URL), userA)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(ownedItemId));

        assertNoUserBData(captureGeneratedPrompt());
    }

    // Verifies that query parameters cannot override RAG ownership.
    @Test
    void shouldIgnoreClientSuppliedUserIdQueryParameter()
            throws Exception {

        Long ownedItemId = createUserAItem();

        createUserBItem();

        clearAiInteractions();

        RagRequestDto request =
                new RagRequestDto(QUESTION, 5);

        mockMvc.perform(
                        authenticated(post(ASK_URL), userA)
                                .param(
                                        "userId",
                                        userB.user().id().toString()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(ownedItemId));

        assertNoUserBData(captureGeneratedPrompt());
    }

    // Verifies that unauthenticated requests cannot consume AI resources.
    @Test
    void shouldRejectUnauthenticatedRequestBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        mockMvc.perform(
                        post(ASK_URL)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new RagRequestDto(QUESTION, 5)
                                ))
                )
                .andExpect(status().isUnauthorized());

        assertNoAiInteractions();
    }

    // Verifies that tampered JWTs cannot access the RAG pipeline.
    @Test
    void shouldRejectTamperedAccessTokenBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        mockMvc.perform(
                        post(ASK_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + tamperTokenSignature(
                                                userA.accessToken()
                                        )
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new RagRequestDto(QUESTION, 5)
                                ))
                )
                .andExpect(status().isUnauthorized());

        assertNoAiInteractions();
    }

    // Verifies that refresh tokens cannot authenticate RAG requests.
    @Test
    void shouldRejectRefreshTokenBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        mockMvc.perform(
                        post(ASK_URL)
                                .header(
                                        "Authorization",
                                        "Bearer " + userA.refreshToken()
                                )
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new RagRequestDto(QUESTION, 5)
                                ))
                )
                .andExpect(status().isUnauthorized());

        assertNoAiInteractions();
    }

    // Verifies that blank questions are rejected before AI processing.
    @Test
    void shouldRejectBlankQuestionBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        performAsk(userA, " ", 5)
                .andExpect(status().isBadRequest());

        assertNoAiInteractions();
    }

    // Verifies that oversized questions are rejected before AI processing.
    @Test
    void shouldRejectOversizedQuestionBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        performAsk(userA, "a".repeat(1001), 5)
                .andExpect(status().isBadRequest());

        assertNoAiInteractions();
    }

    // Verifies that invalid lower retrieval limits are rejected.
    @Test
    void shouldRejectTopKBelowMinimumBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        performAsk(userA, QUESTION, 0)
                .andExpect(status().isBadRequest());

        assertNoAiInteractions();
    }

    // Verifies that excessive retrieval limits are rejected.
    @Test
    void shouldRejectTopKAboveMaximumBeforeAiCalls()
            throws Exception {

        clearAiInteractions();

        performAsk(userA, QUESTION, 11)
                .andExpect(status().isBadRequest());

        assertNoAiInteractions();
    }

    // Verifies that AI failures produce controlled responses without leaking context.
    @Test
    void shouldHandleAiFailureWithoutExposingPrivateContext()
            throws Exception {

        createUserAItem();

        createUserBItem();

        clearAiInteractions();

        doThrow(new RuntimeException("Internal provider failure"))
                .when(aiTextGenerator)
                .generateText(anyString());

        JsonNode response = readResponse(
                performAsk(userA, QUESTION, 5)
                        .andExpect(status().isBadGateway())
                        .andExpect(jsonPath("$.message")
                                .value("Unable to generate an answer at the moment"))
        );

        String prompt = captureGeneratedPrompt();

        assertTrue(prompt.contains(USER_A_CONTENT));

        assertNoUserBData(prompt);

        assertNoUserAData(response.toString());

        assertNoUserBData(response.toString());

        assertFalse(
                response.toString().contains("Internal provider failure")
        );
    }

    // Verifies that empty provider answers produce controlled error responses.
    @Test
    void shouldRejectEmptyAiAnswer()
            throws Exception {

        createUserAItem();

        clearAiInteractions();

        doReturn(" ")
                .when(aiTextGenerator)
                .generateText(anyString());

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message")
                        .value("AI provider returned an empty answer"));

        verify(aiTextGenerator).generateText(anyString());
    }

    // Verifies that source metadata does not expose internal account information.
    @Test
    void shouldNotExposeInternalOwnershipDetailsInResponse()
            throws Exception {

        createUserAItem();

        createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.prompt").doesNotExist())
                .andExpect(jsonPath("$.sources[0].userId").doesNotExist())
                .andExpect(jsonPath("$.sources[0].user").doesNotExist())
                .andExpect(jsonPath("$.sources[0].metadata").doesNotExist())
                .andExpect(jsonPath("$.sources[0].embedding").doesNotExist())
                .andExpect(jsonPath("$.sources[0].passwordHash").doesNotExist());
    }

    // Verifies that source citations correspond to context within the prompt budget.
    @Test
    void shouldReturnOnlySourcesIncludedWithinPromptBudget()
            throws Exception {

        Long firstItemId = createUserAItem();

        Long secondItemId = createItem(
                userA,
                "Secondary Owned Notes",
                USER_A_URL,
                "RELATED_MATCH Secondary architecture documentation."
        );

        String longContent =
                "EXACT_MATCH ALPHA_PRIVATE_CONTEXT "
                        + "Architecture documentation. ".repeat(600);

        addVectorFixture(
                longContent,
                Map.of(
                        "userId", userA.user().id(),
                        "knowledgeItemId", firstItemId
                )
        );

        // Removes the original short vector to avoid equal-score ambiguity.
        jdbcTemplate.update("""
                DELETE FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                  AND id::text <> ?
                """,
                userA.user().id().toString(),
                firstItemId.toString(),
                fixtureVectorIds.getLast()
        );

        createUserBItem();

        clearAiInteractions();

        performAsk(userA, QUESTION, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources.length()").value(1))
                .andExpect(jsonPath("$.sources[0].knowledgeItemId")
                        .value(firstItemId));

        String prompt = captureGeneratedPrompt();

        String context = extractKnowledgeContext(prompt);

        assertTrue(context.length() <= 12000);

        assertTrue(context.contains("ALPHA_PRIVATE_CONTEXT"));

        assertFalse(context.contains("[Source 2]"));

        assertFalse(context.contains("Secondary Owned Notes"));

        assertNotEquals(firstItemId, secondItemId);

        assertNoUserBData(prompt);
    }

    // Configures deterministic embeddings for retrieval and indexing.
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

    // Creates predictable exact, related and unrelated vectors.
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

    // Simulates summarization and returns supplied context for RAG generation.
    private void configureTextGeneration() {

        when(aiTextGenerator.generateText(anyString()))
                .thenAnswer(invocation -> {

                    String prompt = invocation.getArgument(0);

                    if (prompt.contains(CONTEXT_START)
                            && prompt.contains(CONTEXT_END)) {

                        return extractKnowledgeContext(prompt);
                    }

                    return "Test summary generated successfully.";
                });
    }

    // Extracts the actual knowledge context supplied to the AI generator.
    private String extractKnowledgeContext(String prompt) {

        int start = prompt.indexOf(CONTEXT_START);

        int end = prompt.indexOf(CONTEXT_END);

        assertTrue(start >= 0);

        assertTrue(end > start);

        return prompt.substring(
                start + CONTEXT_START.length(),
                end
        ).trim();
    }

    // Registers and tracks a unique integration test account.
    private AuthResponseDto registerUser(String name) {

        String email = "rag-isolation-"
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

    // Creates private knowledge belonging to User A.
    private Long createUserAItem() throws Exception {

        return createItem(
                userA,
                USER_A_TITLE,
                USER_A_URL,
                USER_A_CONTENT
        );
    }

    // Creates private knowledge belonging to User B.
    private Long createUserBItem() throws Exception {

        return createItem(
                userB,
                USER_B_TITLE,
                USER_B_URL,
                USER_B_CONTENT
        );
    }

    // Creates and indexes knowledge using the authenticated HTTP endpoint.
    private Long createItem(
            AuthResponseDto authentication,
            String title,
            String sourceUrl,
            String content
    ) throws Exception {

        KnowledgeItemRequestDto request =
                new KnowledgeItemRequestDto(
                        title,
                        sourceUrl,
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

        Long vectorCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM vector_store_test
                WHERE metadata->>'userId' = ?
                  AND metadata->>'knowledgeItemId' = ?
                """,
                Long.class,
                authentication.user().id().toString(),
                itemId.toString()
        );

        assertNotNull(vectorCount);

        assertTrue(vectorCount > 0);

        return itemId;
    }

    // Inserts a controlled vector fixture with custom ownership metadata.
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

    // Changes indexing status to simulate incomplete knowledge processing.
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

    // Sends an authenticated question to the RAG endpoint.
    private ResultActions performAsk(
            AuthResponseDto authentication,
            String question,
            Integer topK
    ) throws Exception {

        RagRequestDto request =
                new RagRequestDto(question, topK);

        return mockMvc.perform(
                authenticated(post(ASK_URL), authentication)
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

    // Verifies the expected response when no authorized context is available.
    private void assertFallback(ResultActions result)
            throws Exception {

        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.contextFound").value(false))
                .andExpect(jsonPath("$.answer").value(FALLBACK_ANSWER))
                .andExpect(jsonPath("$.sources.length()").value(0));
    }

    // Captures the exact prompt supplied to the AI text generator.
    private String captureGeneratedPrompt() {

        ArgumentCaptor<String> captor =
                ArgumentCaptor.forClass(String.class);

        verify(aiTextGenerator)
                .generateText(captor.capture());

        return captor.getValue();
    }

    // Verifies that User A's private information is absent.
    private void assertNoUserAData(String value) {

        assertFalse(value.contains("ALPHA_PRIVATE_CONTEXT"));

        assertFalse(value.contains(USER_A_TITLE));

        assertFalse(value.contains(USER_A_URL));
    }

    // Verifies that User B's private information is absent.
    private void assertNoUserBData(String value) {

        assertFalse(value.contains("BRAVO_PRIVATE_CONTEXT"));

        assertFalse(value.contains(USER_B_TITLE));

        assertFalse(value.contains(USER_B_URL));
    }

    // Clears interactions caused by knowledge preparation and summarization.
    private void clearAiInteractions() {

        clearInvocations(
                embeddingModel,
                aiTextGenerator
        );
    }

    // Verifies that neither embedding nor text generation was invoked.
    private void assertNoAiInteractions() {

        verifyNoInteractions(
                embeddingModel,
                aiTextGenerator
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
                "RAG isolation tests must use mindshelf_test"
        );
    }
}