package com.mindshelf.rag;

import java.util.List;

// Represents a generated answer and its retrieved knowledge sources.
public record RagResponseDto(

        String question,
        String answer,
        boolean contextFound,
        List<RagSourceDto> sources

) {
}