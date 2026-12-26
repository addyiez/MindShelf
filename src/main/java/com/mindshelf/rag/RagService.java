package com.mindshelf.rag;

import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeSearchRequestDto;
import com.mindshelf.retrieval.KnowledgeSearchResponseDto;
import com.mindshelf.retrieval.KnowledgeSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.List;

// Orchestrates user-scoped retrieval and grounded AI answer generation.
@Slf4j
@Service
@Profile("!test")
@RequiredArgsConstructor
public class RagService {

    private static final String NO_CONTEXT_MESSAGE =
            "I couldn't find relevant information in your saved "
                    + "knowledge to answer this question.";

    private final KnowledgeSearchService knowledgeSearchService;
    private final RagPromptService ragPromptService;
    private final AiTextGenerator aiTextGenerator;

    // Retrieves user-owned knowledge and generates a grounded answer.
    public RagResponseDto ask(
            Long userId,
            RagRequestDto request
    ) {

        if (userId == null || userId <= 0) {

            throw new IllegalArgumentException(
                    "Valid user ID is required"
            );
        }

        String question = request.question().trim();

        KnowledgeSearchRequestDto searchRequest =
                new KnowledgeSearchRequestDto(
                        question,
                        request.topK()
                );

        List<KnowledgeSearchResponseDto> searchResults =
                knowledgeSearchService.search(
                        userId,
                        searchRequest
                );

        if (searchResults.isEmpty()) {

            log.debug(
                    "No relevant knowledge found for RAG request from user {}",
                    userId
            );

            return buildNoContextResponse(question);
        }

        RagPrompt ragPrompt = ragPromptService.buildPrompt(
                question,
                searchResults
        );

        String answer = generateAnswer(ragPrompt.prompt());

        List<RagSourceDto> sources = ragPrompt.includedSources()
                .stream()
                .map(this::mapToSource)
                .toList();

        log.debug(
                "RAG answer generated for user {} using {} knowledge sources",
                userId,
                sources.size()
        );

        return new RagResponseDto(
                question,
                answer,
                true,
                sources
        );
    }

    // Generates an answer and handles AI provider failures.
    private String generateAnswer(String prompt) {

        String answer;

        try {

            answer = aiTextGenerator.generateText(prompt);

        } catch (Exception exception) {

            log.warn("AI answer generation failed");

            throw new RagGenerationException(
                    "Unable to generate an answer at the moment",
                    exception
            );
        }

        if (answer == null || answer.isBlank()) {

            throw new RagGenerationException(
                    "AI provider returned an empty answer"
            );
        }

        return answer.trim();
    }

    // Builds a fallback response without invoking AI generation.
    private RagResponseDto buildNoContextResponse(
            String question
    ) {

        return new RagResponseDto(
                question,
                NO_CONTEXT_MESSAGE,
                false,
                List.of()
        );
    }

    // Maps retrieved knowledge into API source metadata.
    private RagSourceDto mapToSource(
            KnowledgeSearchResponseDto result
    ) {

        return new RagSourceDto(
                result.knowledgeItemId(),
                result.title(),
                result.sourceUrl(),
                result.similarityScore()
        );
    }
}