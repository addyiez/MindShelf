package com.mindshelf.rag;

// Represents a knowledge source provided to the RAG engine.
public record RagSourceDto(

        Long knowledgeItemId,
        String title,
        String sourceUrl,
        Double similarityScore

) {
}