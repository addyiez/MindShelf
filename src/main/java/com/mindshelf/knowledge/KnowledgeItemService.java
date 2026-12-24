package com.mindshelf.knowledge;

import com.mindshelf.retrieval.KnowledgeIndexer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@Transactional
@RequiredArgsConstructor
public class KnowledgeItemService {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final KnowledgeProcessingService knowledgeProcessingService;
    private final KnowledgeIndexer knowledgeIndexer;

    // Create and automatically process a knowledge item
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public KnowledgeItem createKnowledgeItem(
            String title,
            String sourceUrl,
            String content
    ) {
        KnowledgeItem item = new KnowledgeItem(
                title,
                sourceUrl,
                content
        );

        item = knowledgeItemRepository.save(item);

        item = knowledgeProcessingService.summarizeKnowledgeItem(item);

        return knowledgeProcessingService.indexKnowledgeItem(item);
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

    // Update and reprocess a knowledge item
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public KnowledgeItem updateKnowledgeItem(
            Long id,
            String title,
            String sourceUrl,
            String content
    ) {
        KnowledgeItem item = getKnowledgeItemById(id);

        boolean titleChanged =
                !Objects.equals(item.getTitle(), title);

        boolean contentChanged =
                !Objects.equals(item.getContent(), content);

        boolean sourceUrlChanged =
                !Objects.equals(item.getSourceUrl(), sourceUrl);

        boolean summaryRequired =
                titleChanged || contentChanged;

        boolean indexingRequired =
                summaryRequired || sourceUrlChanged;

        if (!indexingRequired) {
            return item;
        }

        item.setTitle(title);
        item.setSourceUrl(sourceUrl);
        item.setContent(content);

        if (summaryRequired) {

            item.setSummary(null);
            item.setStatus(KnowledgeItemStatus.PENDING);
        }

        item.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        item = knowledgeItemRepository.save(item);

        if (summaryRequired) {

            item = knowledgeProcessingService
                    .summarizeKnowledgeItem(item);
        }

        return knowledgeProcessingService
                .indexKnowledgeItem(item);
    }

    // Delete a knowledge item and its associated vectors
    public void deleteKnowledgeItem(Long id) {

        KnowledgeItem item = getKnowledgeItemById(id);

        knowledgeIndexer.deleteKnowledgeItemVectors(id);

        knowledgeItemRepository.delete(item);
    }
}