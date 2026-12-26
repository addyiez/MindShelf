package com.mindshelf.rag;

import com.mindshelf.auth.AuthenticatedUserProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Exposes question answering across the authenticated user's knowledge.
@RestController
@RequestMapping("/api/v1/ask")
@Profile("!test")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    // Returns a grounded answer using the authenticated user's knowledge.
    @PostMapping
    public RagResponseDto ask(
            @Valid @RequestBody RagRequestDto request
    ) {

        Long userId =
                authenticatedUserProvider.getCurrentUserId();

        return ragService.ask(
                userId,
                request
        );
    }
}