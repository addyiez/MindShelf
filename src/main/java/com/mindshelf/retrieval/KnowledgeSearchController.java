package com.mindshelf.retrieval;

import com.mindshelf.auth.AuthenticatedUserProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Exposes semantic search across the authenticated user's knowledge library.
@RestController
@RequestMapping("/api/v1/search")
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeSearchController {

    private final KnowledgeSearchService knowledgeSearchService;

    private final AuthenticatedUserProvider authenticatedUserProvider;

    // Searches knowledge items belonging to the authenticated user.
    @PostMapping
    public List<KnowledgeSearchResponseDto> search(
            @Valid @RequestBody KnowledgeSearchRequestDto request
    ) {

        Long userId =
                authenticatedUserProvider.getCurrentUserId();

        return knowledgeSearchService.search(
                userId,
                request
        );
    }
}