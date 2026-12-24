package com.mindshelf.knowledge;

import com.mindshelf.ai.AiPromptService;
import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeIndexer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class KnowledgeProcessingService {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final AiTextGenerator aiTextGenerator;
    private final AiPromptService aiPromptService;
    private final KnowledgeIndexer knowledgeIndexer;

    public KnowledgeItem summarizeKnowledgeItem(KnowledgeItem item) {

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

    public KnowledgeItem indexKnowledgeItem(KnowledgeItem item) {

        item.setIndexingStatus(KnowledgeIndexingStatus.PROCESSING);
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
}