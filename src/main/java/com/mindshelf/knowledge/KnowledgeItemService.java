package com.mindshelf.knowledge;

import com.mindshelf.ai.AiPromptService;
import com.mindshelf.ai.AiTextGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class KnowledgeItemService {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final AiTextGenerator aiTextGenerator;
    private final AiPromptService aiPromptService;

    public KnowledgeItemService(
            KnowledgeItemRepository knowledgeItemRepository,
            AiTextGenerator aiTextGenerator,
            AiPromptService aiPromptService
    ) {
        this.knowledgeItemRepository = knowledgeItemRepository;
        this.aiTextGenerator = aiTextGenerator;
        this.aiPromptService = aiPromptService;
    }

    // Create and automatically summarize a knowledge item
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public KnowledgeItem createKnowledgeItem(
            String title,
            String sourceUrl,
            String content
    ) {
        KnowledgeItem item = new KnowledgeItem(title, sourceUrl, content);

        // Save the item before calling the AI provider.
        item = knowledgeItemRepository.save(item);

        try {
            item.setStatus(KnowledgeItemStatus.PROCESSING);
            item = knowledgeItemRepository.save(item);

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
            item.setStatus(KnowledgeItemStatus.FAILED);
        }

        return knowledgeItemRepository.save(item);
    }

    // Retrieve all knowledge items
    @Transactional(readOnly = true)
    public List<KnowledgeItem> getAllKnowledgeItems() {
        return knowledgeItemRepository.findAll();
    }

    // Retrieve a knowledge item by ID
    @Transactional(readOnly = true)
    public KnowledgeItem getKnowledgeItemById(Long id) {
        return knowledgeItemRepository.findById(id)
                .orElseThrow(() ->
                        new KnowledgeItemNotFoundException(id)
                );
    }

    // Delete a knowledge item
    public void deleteKnowledgeItem(Long id) {
        KnowledgeItem item = getKnowledgeItemById(id);
        knowledgeItemRepository.delete(item);
    }

    // Update a knowledge item
    public KnowledgeItem updateKnowledgeItem(
            Long id,
            String title,
            String sourceUrl,
            String content
    ) {
        KnowledgeItem item = getKnowledgeItemById(id);

        item.setTitle(title);
        item.setSourceUrl(sourceUrl);
        item.setContent(content);

        return knowledgeItemRepository.save(item);
    }
}
