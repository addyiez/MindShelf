package com.mindshelf.rag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Represents a question submitted to the RAG engine.
public record RagRequestDto(

        @NotBlank(message = "Question is required")
        @Size(
                max = 1000,
                message = "Question must not exceed 1000 characters"
        )
        String question,

        @Min(value = 1, message = "TopK must be at least 1")
        @Max(value = 10, message = "TopK must not exceed 10")
        Integer topK

) {

    // Applies the default retrieval limit when topK is omitted.
    public RagRequestDto {
        if (topK == null) {
            topK = 5;
        }
    }
}