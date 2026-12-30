package com.mindshelf.retrieval;

// Represents a matched knowledge item and its semantic similarity score.
public record KnowledgeSearchResponseDto(

        Long knowledgeItemId,

        String title,

        String sourceUrl,

        String matchedContent,

        Double similarityScore

) {
}