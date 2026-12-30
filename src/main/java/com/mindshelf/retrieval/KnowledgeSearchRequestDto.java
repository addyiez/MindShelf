package com.mindshelf.retrieval;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Represents a semantic search request with a query and result limit.
public record KnowledgeSearchRequestDto(

        @NotBlank(message = "Search query is required")
        @Size(
                max = 1000,
                message = "Search query cannot exceed 1000 characters"
        )
        String query,

        @Min(value = 1, message = "Top K must be at least 1")
        @Max(value = 20, message = "Top K cannot exceed 20")
        Integer topK

) {

    private static final int DEFAULT_TOP_K = 5;

    // Applies the default result limit when top K is not provided.
    public KnowledgeSearchRequestDto {
        if (topK == null) {
            topK = DEFAULT_TOP_K;
        }
    }
}