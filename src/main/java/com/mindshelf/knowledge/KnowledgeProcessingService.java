package com.mindshelf.knowledge;

import com.mindshelf.ai.AiPromptService;
import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeIndexer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// Coordinates summarization and indexing of user-owned knowledge.
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class KnowledgeProcessingService {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final AiTextGenerator aiTextGenerator;
    private final AiPromptService aiPromptService;
    private final KnowledgeIndexer knowledgeIndexer;

    // Generates and persists an AI summary for an owned knowledge item.
    public KnowledgeItem summarizeKnowledgeItem(KnowledgeItem item) {

        validateKnowledgeItem(item);

        item.setStatus(KnowledgeItemStatus.PROCESSING);

        item = knowledgeItemRepository.save(item);

        try {

            String prompt = aiPromptService.buildSummaryPrompt(
                    item.getTitle(),
                    item.getContent()
            );

            String summary = aiTextGenerator.generateText(prompt);

            if (summary == null || summary.isBlank()) {

                throw new IllegalStateException(
                        "AI provider returned an empty summary"
                );
            }

            item.setSummary(summary.trim());
            item.setStatus(KnowledgeItemStatus.COMPLETED);

        } catch (Exception exception) {

            log.error(
                    "Failed to summarize knowledge item {}",
                    item.getId(),
                    exception
            );

            item.setStatus(KnowledgeItemStatus.FAILED);
        }

        return knowledgeItemRepository.save(item);
    }

    // Generates embeddings and persists the indexing result.
    public KnowledgeItem indexKnowledgeItem(KnowledgeItem item) {

        validateKnowledgeItem(item);

        item.setIndexingStatus(
                KnowledgeIndexingStatus.PROCESSING
        );

        item = knowledgeItemRepository.save(item);

        try {

            knowledgeIndexer.indexKnowledgeItem(item);

            item.setIndexingStatus(
                    KnowledgeIndexingStatus.COMPLETED
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to index knowledge item {}",
                    item.getId(),
                    exception
            );

            item.setIndexingStatus(
                    KnowledgeIndexingStatus.FAILED
            );
        }

        return knowledgeItemRepository.save(item);
    }

    // Ensures that only persisted knowledge with a valid owner is processed.
    private void validateKnowledgeItem(KnowledgeItem item) {

        if (item == null) {

            throw new IllegalArgumentException(
                    "Knowledge item must not be null"
            );
        }

        if (item.getId() == null || item.getId() <= 0) {

            throw new IllegalArgumentException(
                    "Knowledge item must be persisted before processing"
            );
        }

        if (item.getUser() == null
                || item.getUser().getId() == null
                || item.getUser().getId() <= 0) {

            throw new IllegalArgumentException(
                    "Knowledge item must have a valid owner before processing"
            );
        }
    }
}