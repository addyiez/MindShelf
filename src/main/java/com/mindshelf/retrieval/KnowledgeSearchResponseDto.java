package com.mindshelf.retrieval;

public record KnowledgeSearchResponseDto(

        Long knowledgeItemId,

        String title,

        String sourceUrl,

        String matchedContent,

        Double similarityScore

) {
}