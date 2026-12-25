package com.mindshelf.rag;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Exposes the question-answering capabilities of the RAG engine.
@RestController
@RequestMapping("/api/v1/ask")
@Profile("!test")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;

    // Accepts a question and returns a grounded answer with sources.
    @PostMapping
    public RagResponseDto ask(
            @Valid @RequestBody RagRequestDto request
    ) {
        return ragService.ask(request);
    }
}