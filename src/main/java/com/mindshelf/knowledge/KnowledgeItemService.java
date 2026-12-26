package com.mindshelf.knowledge;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import com.mindshelf.auth.exception.UserNotFoundException;
import com.mindshelf.retrieval.KnowledgeIndexer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

// Manages user-owned knowledge items and their processing lifecycle.
@Service
@Transactional
@RequiredArgsConstructor
public class KnowledgeItemService {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final KnowledgeProcessingService knowledgeProcessingService;
    private final KnowledgeIndexer knowledgeIndexer;
    private final UserRepository userRepository;

    // Creates and automatically processes a knowledge item for a user.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public KnowledgeItem createKnowledgeItem(
            Long userId,
            String title,
            String sourceUrl,
            String content
    ) {

        User user = userRepository.findById(userId)
                .orElseThrow(UserNotFoundException::new);

        KnowledgeItem item = new KnowledgeItem(
                user,
                title,
                sourceUrl,
                content
        );

        item = knowledgeItemRepository.save(item);

        item = knowledgeProcessingService
                .summarizeKnowledgeItem(item);

        return knowledgeProcessingService
                .indexKnowledgeItem(item);
    }

    // Retrieves all knowledge items belonging to a user.
    @Transactional(readOnly = true)
    public List<KnowledgeItem> getAllKnowledgeItems(
            Long userId
    ) {

        return knowledgeItemRepository.findByUserId(userId);
    }

    // Retrieves a knowledge item only if it belongs to the user.
    @Transactional(readOnly = true)
    public KnowledgeItem getKnowledgeItemById(
            Long userId,
            Long id
    ) {

        return knowledgeItemRepository
                .findByIdAndUserId(id, userId)
                .orElseThrow(() ->
                        new KnowledgeItemNotFoundException(id)
                );
    }

    // Updates and reprocesses a knowledge item owned by the user.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public KnowledgeItem updateKnowledgeItem(
            Long userId,
            Long id,
            String title,
            String sourceUrl,
            String content
    ) {

        KnowledgeItem item =
                getKnowledgeItemById(userId, id);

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

            item.setStatus(
                    KnowledgeItemStatus.PENDING
            );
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

    // Deletes an owned knowledge item and its associated vectors.
    public void deleteKnowledgeItem(Long userId, Long id) {

        KnowledgeItem item = getKnowledgeItemById(userId, id);

        knowledgeIndexer.deleteKnowledgeItemVectors(userId, id);

        knowledgeItemRepository.delete(item);
    }
}