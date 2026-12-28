package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

// Provides a no-operation indexer for regular automated tests.
@Component
@Profile("test & !indexing-test")
public class TestKnowledgeIndexer implements KnowledgeIndexer {

    // Skips external embedding generation during regular tests.
    @Override
    public void indexKnowledgeItem(KnowledgeItem knowledgeItem) {
        // No external embedding calls during regular tests.
    }

    // Skips user-scoped vector deletion during regular tests.
    @Override
    public void deleteKnowledgeItemVectors(
            Long userId,
            Long knowledgeItemId
    ) {
        // No vector database operations during regular tests.
    }
}