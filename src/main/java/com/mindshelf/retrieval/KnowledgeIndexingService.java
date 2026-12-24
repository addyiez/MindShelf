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

@Slf4j
@Service
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeIndexingService implements KnowledgeIndexer{

    private static final String KNOWLEDGE_ITEM_ID =
            "knowledgeItemId";

    private final KnowledgeChunkService knowledgeChunkService;
    private final VectorStore vectorStore;

    @Override
    @Transactional
    public void indexKnowledgeItem(KnowledgeItem knowledgeItem) {

        validateKnowledgeItem(knowledgeItem);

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

            deleteKnowledgeItemVectors(knowledgeItemId);

            vectorStore.add(chunks);

            log.info(
                    "Successfully indexed knowledge item {} with {} chunks",
                    knowledgeItemId,
                    chunks.size()
            );

        } catch (KnowledgeIndexingException exception) {
            throw exception;

        } catch (Exception exception) {

            log.error(
                    "Failed to index knowledge item {}",
                    knowledgeItemId,
                    exception
            );

            throw new KnowledgeIndexingException(
                    "Failed to index knowledge item: "
                            + knowledgeItemId,
                    exception
            );
        }
    }

    @Override
    @Transactional
    public void deleteKnowledgeItemVectors(Long knowledgeItemId) {

        if (knowledgeItemId == null) {
            throw new IllegalArgumentException(
                    "Knowledge item ID must not be null"
            );
        }

        try {
            FilterExpressionBuilder builder =
                    new FilterExpressionBuilder();

            vectorStore.delete(
                    builder.eq(
                            KNOWLEDGE_ITEM_ID,
                            knowledgeItemId
                    ).build()
            );

            log.debug(
                    "Removed existing vectors for knowledge item {}",
                    knowledgeItemId
            );

        } catch (Exception exception) {

            throw new KnowledgeIndexingException(
                    "Failed to delete vectors for knowledge item: "
                            + knowledgeItemId,
                    exception
            );
        }
    }

    private void validateKnowledgeItem(
            KnowledgeItem knowledgeItem) {

        if (knowledgeItem == null) {
            throw new IllegalArgumentException(
                    "Knowledge item must not be null"
            );
        }

        if (knowledgeItem.getId() == null) {
            throw new IllegalArgumentException(
                    "Knowledge item must be persisted before indexing"
            );
        }
    }
}