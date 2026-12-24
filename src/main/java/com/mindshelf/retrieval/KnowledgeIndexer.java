package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;

public interface KnowledgeIndexer {

    void indexKnowledgeItem(KnowledgeItem knowledgeItem);

    void deleteKnowledgeItemVectors(Long knowledgeItemId);
}