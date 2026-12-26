package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;

// Defines operations for indexing and deleting user-owned knowledge vectors.
public interface KnowledgeIndexer {

    // Indexes the content of an owned knowledge item.
    void indexKnowledgeItem(KnowledgeItem knowledgeItem);

    // Deletes vectors belonging to a specific user and knowledge item.
    void deleteKnowledgeItemVectors(
            Long userId,
            Long knowledgeItemId
    );
}