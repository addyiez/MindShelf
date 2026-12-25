package com.mindshelf.rag;

import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeSearchRequestDto;
import com.mindshelf.retrieval.KnowledgeSearchResponseDto;
import com.mindshelf.retrieval.KnowledgeSearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Tests RAG orchestration without invoking external AI services.
@ExtendWith(MockitoExtension.class)
class RagServiceTest {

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

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(results);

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
                new RagRequestDto(question, 5)
        );

        assertEquals(question, response.question());

        assertEquals(
                "pgvector supports vector similarity search. [Source 1]",
                response.answer()
        );

        assertTrue(response.contextFound());
        assertEquals(1, response.sources().size());

        RagSourceDto responseSource = response.sources().getFirst();

        assertEquals(24L, responseSource.knowledgeItemId());
        assertEquals(source.title(), responseSource.title());
        assertEquals(source.sourceUrl(), responseSource.sourceUrl());

        assertEquals(
                source.similarityScore(),
                responseSource.similarityScore()
        );

        verify(aiTextGenerator).generateText("Generated prompt");
    }

    // Verifies that unrelated questions skip AI answer generation.
    @Test
    void shouldReturnFallbackWhenNoContextIsFound() {

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        RagResponseDto response = ragService.ask(
                new RagRequestDto("How do I bake a cake?", 5)
        );

        assertFalse(response.contextFound());
        assertTrue(response.sources().isEmpty());

        assertEquals(
                "I couldn't find relevant information in your saved "
                        + "knowledge to answer this question.",
                response.answer()
        );

        verifyNoInteractions(
                ragPromptService,
                aiTextGenerator
        );
    }

    // Verifies that the question and retrieval limit are forwarded correctly.
    @Test
    void shouldForwardQuestionAndTopKToSearchService() {

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        ragService.ask(
                new RagRequestDto("What is Spring Boot?", 3)
        );

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(
                        KnowledgeSearchRequestDto.class
                );

        verify(knowledgeSearchService).search(captor.capture());

        assertEquals(
                "What is Spring Boot?",
                captor.getValue().query()
        );

        assertEquals(3, captor.getValue().topK());
    }

    // Verifies that unnecessary whitespace is removed from questions.
    @Test
    void shouldTrimQuestionBeforeRetrieval() {

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(List.of());

        RagResponseDto response = ragService.ask(
                new RagRequestDto("  What is Spring Boot?  ", 5)
        );

        ArgumentCaptor<KnowledgeSearchRequestDto> captor =
                ArgumentCaptor.forClass(
                        KnowledgeSearchRequestDto.class
                );

        verify(knowledgeSearchService).search(captor.capture());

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

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(results);

        when(ragPromptService.buildPrompt(question, results))
                .thenReturn(new RagPrompt(
                        "Limited context prompt",
                        List.of(first)
                ));

        when(aiTextGenerator.generateText("Limited context prompt"))
                .thenReturn("Vector database explanation");

        RagResponseDto response = ragService.ask(
                new RagRequestDto(question, 5)
        );

        assertEquals(1, response.sources().size());

        assertEquals(
                24L,
                response.sources().getFirst().knowledgeItemId()
        );
    }

    // Verifies that AI provider failures become controlled RAG exceptions.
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
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        assertEquals(
                "Unable to generate an answer at the moment",
                exception.getMessage()
        );

        assertSame(providerException, exception.getCause());
    }

    // Verifies that a null AI response is treated as a generation failure.
    @Test
    void shouldRejectNullAiResponse() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn(null);

        RagGenerationException exception = assertThrows(
                RagGenerationException.class,
                () -> ragService.ask(
                        new RagRequestDto("What is pgvector?", 5)
                )
        );

        assertEquals(
                "AI provider returned an empty answer",
                exception.getMessage()
        );
    }

    // Verifies that a blank AI response is treated as a generation failure.
    @Test
    void shouldRejectBlankAiResponse() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn("   ");

        assertThrows(
                RagGenerationException.class,
                () -> ragService.ask(
                        new RagRequestDto("What is pgvector?", 5)
                )
        );
    }

    // Verifies that generated answers are trimmed before being returned.
    @Test
    void shouldTrimGeneratedAnswer() {

        prepareGeneration();

        when(aiTextGenerator.generateText("Generated prompt"))
                .thenReturn("  pgvector supports vector search.  ");

        RagResponseDto response = ragService.ask(
                new RagRequestDto("What is pgvector?", 5)
        );

        assertEquals(
                "pgvector supports vector search.",
                response.answer()
        );
    }

    // Prepares successful retrieval and prompt construction for generation tests.
    private void prepareGeneration() {

        List<KnowledgeSearchResponseDto> results =
                List.of(createSource(24L));

        when(knowledgeSearchService.search(
                any(KnowledgeSearchRequestDto.class)
        )).thenReturn(results);

        when(ragPromptService.buildPrompt(
                "What is pgvector?",
                results
        )).thenReturn(new RagPrompt(
                "Generated prompt",
                results
        ));
    }

    // Creates reusable search results for RAG service tests.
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