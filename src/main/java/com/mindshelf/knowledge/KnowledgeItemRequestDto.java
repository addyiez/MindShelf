package com.mindshelf.knowledge;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Represents the request data for creating or updating a knowledge item.
public record KnowledgeItemRequestDto(

        @NotBlank(message = "Title is required")
        @Size(max = 500, message = "Title cannot exceed 500 characters")
        String title,

        @Size(max = 2048, message = "Source URL cannot exceed 2048 characters")
        String sourceUrl,

        @NotBlank(message = "Content is required")
        String content

) {
}
