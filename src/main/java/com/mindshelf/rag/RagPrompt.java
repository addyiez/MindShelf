package com.mindshelf.rag;

import com.mindshelf.retrieval.KnowledgeSearchResponseDto;

import java.util.List;

// Holds the generated prompt and the knowledge included in its context.
public record RagPrompt(

        String prompt,
        List<KnowledgeSearchResponseDto> includedSources

) {
}