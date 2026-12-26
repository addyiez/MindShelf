package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// Manages vector indexing and deletion for user-owned knowledge items.
@Slf4j
@Service
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeIndexingService implements KnowledgeIndexer {

    private static final String USER_ID = "userId";

    private static final String KNOWLEDGE_ITEM_ID =
            "knowledgeItemId";

    private final KnowledgeChunkService knowledgeChunkService;
    private final VectorStore vectorStore;

    // Generates and stores ownership-aware knowledge embeddings.
    @Override
    @Transactional
    public void indexKnowledgeItem(KnowledgeItem knowledgeItem) {

        validateKnowledgeItem(knowledgeItem);

        Long userId = knowledgeItem.getUser().getId();

        Long knowledgeItemId = knowledgeItem.getId();

        try {

            List<Document> chunks =
                    knowledgeChunkService.chunkKnowledgeItem(
                            knowledgeItem
                    );

            if (chunks.isEmpty()) {

                throw new KnowledgeIndexingException(
                        "No indexable chunks generated for knowledge item: "
                                + knowledgeItemId
                );
            }

            deleteKnowledgeItemVectors(
                    userId,
                    knowledgeItemId
            );

            vectorStore.add(chunks);

            log.info(
                    "Successfully indexed knowledge item {} for user {} with {} chunks",
                    knowledgeItemId,
                    userId,
                    chunks.size()
            );

        } catch (KnowledgeIndexingException exception) {

            throw exception;

        } catch (Exception exception) {

            log.error(
                    "Failed to index knowledge item {} for user {}",
                    knowledgeItemId,
                    userId,
                    exception
            );

            throw new KnowledgeIndexingException(
                    "Failed to index knowledge item: "
                            + knowledgeItemId,
                    exception
            );
        }
    }

    // Removes vectors matching both the owner and knowledge item ID.
    @Override
    @Transactional
    public void deleteKnowledgeItemVectors(
            Long userId,
            Long knowledgeItemId
    ) {

        if (userId == null || userId <= 0) {

            throw new IllegalArgumentException(
                    "Valid user ID is required"
            );
        }

        if (knowledgeItemId == null || knowledgeItemId <= 0) {

            throw new IllegalArgumentException(
                    "Valid knowledge item ID is required"
            );
        }

        try {

            FilterExpressionBuilder builder =
                    new FilterExpressionBuilder();

            vectorStore.delete(
                    builder.and(
                            builder.eq(USER_ID, userId),
                            builder.eq(
                                    KNOWLEDGE_ITEM_ID,
                                    knowledgeItemId
                            )
                    ).build()
            );

            log.debug(
                    "Removed existing vectors for knowledge item {} owned by user {}",
                    knowledgeItemId,
                    userId
            );

        } catch (Exception exception) {

            throw new KnowledgeIndexingException(
                    "Failed to delete vectors for knowledge item: "
                            + knowledgeItemId,
                    exception
            );
        }
    }

    // Validates that a persisted knowledge item has a valid owner.
    private void validateKnowledgeItem(
            KnowledgeItem knowledgeItem) {

        if (knowledgeItem == null) {

            throw new IllegalArgumentException(
                    "Knowledge item must not be null"
            );
        }

        if (knowledgeItem.getId() == null
                || knowledgeItem.getId() <= 0) {

            throw new IllegalArgumentException(
                    "Knowledge item must be persisted before indexing"
            );
        }

        if (knowledgeItem.getUser() == null
                || knowledgeItem.getUser().getId() == null
                || knowledgeItem.getUser().getId() <= 0) {

            throw new IllegalArgumentException(
                    "Knowledge item must have a valid owner before indexing"
            );
        }
    }
}