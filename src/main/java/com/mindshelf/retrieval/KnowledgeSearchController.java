package com.mindshelf.retrieval;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/search")
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeSearchController {

    private final KnowledgeSearchService knowledgeSearchService;

    @PostMapping
    public List<KnowledgeSearchResponseDto> search(
            @Valid @RequestBody KnowledgeSearchRequestDto request
    ) {
        return knowledgeSearchService.search(request);
    }
}