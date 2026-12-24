package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test & !indexing-test")
public class TestKnowledgeIndexer implements KnowledgeIndexer {

    @Override
    public void indexKnowledgeItem(KnowledgeItem knowledgeItem) {
        // No external embedding calls during regular tests.
    }

    @Override
    public void deleteKnowledgeItemVectors(Long knowledgeItemId) {
        // No vector database operations during regular tests.
    }
}