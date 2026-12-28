package com.mindshelf.rag;

import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeSearchRequestDto;
import com.mindshelf.retrieval.KnowledgeSearchResponseDto;
import com.mindshelf.retrieval.KnowledgeSearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies user-specific RAG retrieval and answer generation.
@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    private static final String FALLBACK_ANSWER =
            "I couldn't find relevant information in your saved "
                    + "knowledge to answer this question.";

    @Mock
    private KnowledgeSearchService knowledgeSearchService;

    @Mock
    private RagPromptService ragPromptService;

    @Mock
    private AiTextGenerator aiTextGenerator;

    @InjectMocks
    private RagService ragService;

    // Verifies successful answer generation with retrieved sources.
    @Test
    void shouldGenerateAnswerWithSources() {

        String question = "What is pgvector?";

        KnowledgeSearchResponseDto source = createSource(24L);

        List<KnowledgeSearchResponseDto> results =
                List.of(source);

        prepareSearchResults(USER_ID, results);

        when(ragPromptService.buildPrompt(question, results))
                .thenReturn(new RagPrompt(
                        "Generated prompt",
                        results
                ));

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn(
                        "pgvector supports vector similarity search. [Source 1]"
                );

        RagResponseDto response = ragService.ask(
                USER_ID,
                new RagRequestDto(question, 5)
        );

        assertEquals(question, response.question());

        assertEquals(
                "pgvector supports vector similarity search. [Source 1]",
                response.answer()
        );

        assertTrue(response.contextFound());

        assertEquals(1, response.sources().size());

        RagSourceDto responseSource =
                response.sources().getFirst();

        assertEquals(24L, responseSource.knowledgeItemId());

        assertEquals(source.title(), responseSource.title());

        assertEquals(source.sourceUrl(), responseSource.sourceUrl());

        assertEquals(
                source.similarityScore(),
                responseSource.similarityScore()
        );

        InOrder inOrder = inOrder(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );

        inOrder.verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(question, 5)
        );

        inOrder.verify(ragPromptService)
                .buildPrompt(question, results);

        inOrder.verify(aiTextGenerator)
                .generateText("Generated prompt");
    }

    // Verifies that unrelated questions skip AI generation.
    @Test
    void shouldReturnFallbackWhenNoContextIsFound() {

        prepareSearchResults(USER_ID, List.of());

        RagResponseDto response = ragService.ask(
                USER_ID,
                new RagRequestDto("How do I bake a cake?", 5)
        );

        assertFalse(response.contextFound());

        assertTrue(response.sources().isEmpty());

        assertEquals(FALLBACK_ANSWER, response.answer());

        verifyNoInteractions(
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that the user ID, question and topK reach retrieval.
    @Test
    void shouldForwardQuestionAndTopKToSearchService() {

        prepareSearchResults(USER_ID, List.of());

        ragService.ask(
                USER_ID,
                new RagRequestDto("What is Spring Boot?", 3)
        );

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(
                        KnowledgeSearchRequestDto.class
                );

        verify(knowledgeSearchService).search(
                eq(USER_ID),
                captor.capture()
        );

        assertEquals(
                "What is Spring Boot?",
                captor.getValue().query()
        );

        assertEquals(3, captor.getValue().topK());
    }

    // Verifies that questions are trimmed before retrieval.
    @Test
    void shouldTrimQuestionBeforeRetrieval() {

        prepareSearchResults(USER_ID, List.of());

        RagResponseDto response = ragService.ask(
                USER_ID,
                new RagRequestDto("  What is Spring Boot?  ", 5)
        );

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(
                        KnowledgeSearchRequestDto.class
                );

        verify(knowledgeSearchService).search(
                eq(USER_ID),
                captor.capture()
        );

        assertEquals(
                "What is Spring Boot?",
                captor.getValue().query()
        );

        assertEquals(
                "What is Spring Boot?",
                response.question()
        );
    }

    // Verifies that only sources included in the prompt are returned.
    @Test
    void shouldReturnOnlyIncludedPromptSources() {

        String question = "Explain vector databases";

        KnowledgeSearchResponseDto first = createSource(24L);

        KnowledgeSearchResponseDto second = createSource(25L);

        List<KnowledgeSearchResponseDto> results =
                List.of(first, second);

        prepareSearchResults(USER_ID, results);

        when(ragPromptService.buildPrompt(question, results))
                .thenReturn(new RagPrompt(
                        "Limited context prompt",
                        List.of(first)
                ));

        when(aiTextGenerator.generateText("Limited context prompt"))
                .thenReturn("Vector database explanation");

        RagResponseDto response = ragService.ask(
                USER_ID,
                new RagRequestDto(question, 5)
        );

        assertEquals(1, response.sources().size());

        assertEquals(
                24L,
                response.sources().getFirst().knowledgeItemId()
        );
    }

    // Verifies that provider failures become controlled RAG exceptions.
    @Test
    void shouldThrowRagGenerationExceptionWhenAiFails() {

        prepareGeneration();

        RuntimeException providerException =
                new RuntimeException("Provider unavailable");

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenThrow(providerException);

        RagGenerationException exception = assertThrows(
                RagGenerationException.class,
                () -> ragService.ask(
                        USER_ID,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        assertEquals(
                "Unable to generate an answer at the moment",
                exception.getMessage()
        );

        assertSame(providerException, exception.getCause());
    }

    // Verifies that null AI responses are rejected.
    @Test
    void shouldRejectNullAiResponse() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn(null);

        RagGenerationException exception = assertThrows(
                RagGenerationException.class,
                () -> ragService.ask(
                        USER_ID,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        assertEquals(
                "AI provider returned an empty answer",
                exception.getMessage()
        );
    }

    // Verifies that blank AI responses are rejected.
    @Test
    void shouldRejectBlankAiResponse() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn("   ");

        assertThrows(
                RagGenerationException.class,
                () -> ragService.ask(
                        USER_ID,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );
    }

    // Verifies that generated answers are trimmed before returning.
    @Test
    void shouldTrimGeneratedAnswer() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn("  pgvector supports vector search.  ");

        RagResponseDto response = ragService.ask(
                USER_ID,
                new RagRequestDto("What is pgvector?", 5)
        );

        assertEquals(
                "pgvector supports vector search.",
                response.answer()
        );
    }

    // Verifies that different users receive their own retrieved context.
    @Test
    void shouldGenerateAnswersUsingUserSpecificContext() {

        String question = "Explain my saved notes";

        KnowledgeSearchResponseDto firstUserSource =
                new KnowledgeSearchResponseDto(
                        24L,
                        "Spring Boot",
                        "https://spring.io",
                        "Spring Boot provides automatic configuration.",
                        0.95
                );

        KnowledgeSearchResponseDto secondUserSource =
                new KnowledgeSearchResponseDto(
                        25L,
                        "PostgreSQL",
                        "https://postgresql.org",
                        "PostgreSQL supports relational data storage.",
                        0.90
                );

        List<KnowledgeSearchResponseDto> firstUserResults =
                List.of(firstUserSource);

        List<KnowledgeSearchResponseDto> secondUserResults =
                List.of(secondUserSource);

        prepareSearchResults(USER_ID, firstUserResults);

        prepareSearchResults(OTHER_USER_ID, secondUserResults);

        when(ragPromptService.buildPrompt(
                question,
                firstUserResults
        )).thenReturn(new RagPrompt(
                "First user prompt",
                firstUserResults
        ));

        when(ragPromptService.buildPrompt(
                question,
                secondUserResults
        )).thenReturn(new RagPrompt(
                "Second user prompt",
                secondUserResults
        ));

        when(aiTextGenerator.generateText("First user prompt"))
                .thenReturn("Spring Boot provides automatic configuration.");

        when(aiTextGenerator.generateText("Second user prompt"))
                .thenReturn("PostgreSQL supports relational data storage.");

        RagResponseDto firstResponse = ragService.ask(
                USER_ID,
                new RagRequestDto(question, 5)
        );

        RagResponseDto secondResponse = ragService.ask(
                OTHER_USER_ID,
                new RagRequestDto(question, 5)
        );

        assertTrue(firstResponse.contextFound());

        assertTrue(secondResponse.contextFound());

        assertEquals(
                "Spring Boot provides automatic configuration.",
                firstResponse.answer()
        );

        assertEquals(
                "PostgreSQL supports relational data storage.",
                secondResponse.answer()
        );

        assertEquals(1, firstResponse.sources().size());

        assertEquals(1, secondResponse.sources().size());

        assertEquals(
                24L,
                firstResponse.sources().getFirst().knowledgeItemId()
        );

        assertEquals(
                25L,
                secondResponse.sources().getFirst().knowledgeItemId()
        );

        verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(question, 5)
        );

        verify(knowledgeSearchService).search(
                OTHER_USER_ID,
                new KnowledgeSearchRequestDto(question, 5)
        );

        verify(ragPromptService)
                .buildPrompt(question, firstUserResults);

        verify(ragPromptService)
                .buildPrompt(question, secondUserResults);

        verify(aiTextGenerator)
                .generateText("First user prompt");

        verify(aiTextGenerator)
                .generateText("Second user prompt");

        verifyNoMoreInteractions(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that another user's available context is not reused.
    @Test
    void shouldNotReuseContextFromAnotherUser() {

        String question = "What is pgvector?";

        List<KnowledgeSearchResponseDto> firstUserResults =
                List.of(createSource(24L));

        prepareSearchResults(USER_ID, firstUserResults);

        prepareSearchResults(OTHER_USER_ID, List.of());

        when(ragPromptService.buildPrompt(
                question,
                firstUserResults
        )).thenReturn(new RagPrompt(
                "Generated prompt",
                firstUserResults
        ));

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn("pgvector supports vector similarity search.");

        RagResponseDto firstResponse = ragService.ask(
                USER_ID,
                new RagRequestDto(question, 5)
        );

        RagResponseDto secondResponse = ragService.ask(
                OTHER_USER_ID,
                new RagRequestDto(question, 5)
        );

        assertTrue(firstResponse.contextFound());

        assertEquals(1, firstResponse.sources().size());

        assertFalse(secondResponse.contextFound());

        assertTrue(secondResponse.sources().isEmpty());

        assertEquals(FALLBACK_ANSWER, secondResponse.answer());

        verify(knowledgeSearchService).search(
                USER_ID,
                new KnowledgeSearchRequestDto(question, 5)
        );

        verify(knowledgeSearchService).search(
                OTHER_USER_ID,
                new KnowledgeSearchRequestDto(question, 5)
        );

        verify(ragPromptService, times(1))
                .buildPrompt(question, firstUserResults);

        verify(aiTextGenerator, times(1))
                .generateText("Generated prompt");

        verifyNoMoreInteractions(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that requests without a user identifier are rejected.
    @Test
    void shouldRejectNullUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> ragService.ask(
                        null,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        verifyNoInteractions(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that zero is rejected as a user identifier.
    @Test
    void shouldRejectZeroUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> ragService.ask(
                        0L,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        verifyNoInteractions(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that negative user identifiers are rejected.
    @Test
    void shouldRejectNegativeUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> ragService.ask(
                        -1L,
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        verifyNoInteractions(
                knowledgeSearchService,
                ragPromptService,
                aiTextGenerator
        );
    }

    // Configures search results for a specific user.
    private void prepareSearchResults(
            Long userId,
            List<KnowledgeSearchResponseDto> results
    ) {

        when(knowledgeSearchService.search(
                eq(userId),
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(results);
    }

    // Prepares successful retrieval and prompt construction.
    private void prepareGeneration() {

        List<KnowledgeSearchResponseDto> results =
                List.of(createSource(24L));

        prepareSearchResults(USER_ID, results);

        when(ragPromptService.buildPrompt(
                "What is pgvector?",
                results
        )).thenReturn(new RagPrompt(
                "Generated prompt",
                results
        ));
    }

    // Creates reusable search results for RAG tests.
    private KnowledgeSearchResponseDto createSource(Long id) {

        return new KnowledgeSearchResponseDto(
                id,
                "PostgreSQL and pgvector",
                "https://github.com/pgvector/pgvector",
                "pgvector supports vector similarity search.",
                0.85
        );
    }
}