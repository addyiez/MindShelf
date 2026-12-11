package com.mindshelf.knowledge;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class KnowledgeItemService {

    private final KnowledgeItemRepository knowledgeItemRepository;

    public KnowledgeItemService(KnowledgeItemRepository knowledgeItemRepository) {
        this.knowledgeItemRepository = knowledgeItemRepository;
    }

    // Create a new knowledge item
    public KnowledgeItem createKnowledgeItem(
            String title,
            String sourceUrl,
            String content
    ) {
        KnowledgeItem item = new KnowledgeItem(title, sourceUrl, content);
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
