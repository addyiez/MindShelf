package com.mindshelf.knowledge;

import com.mindshelf.auth.AuthenticatedUserProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Exposes REST endpoints for managing user-owned knowledge items.
@RestController
@RequestMapping("/api/v1/knowledge-items")
@RequiredArgsConstructor
public class KnowledgeItemController {

    private final KnowledgeItemService knowledgeItemService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    // Creates a knowledge item for the authenticated user.
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeItemResponseDto createKnowledgeItem(
            @Valid @RequestBody KnowledgeItemRequestDto request
    ) {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        KnowledgeItem item = knowledgeItemService.createKnowledgeItem(
                userId,
                request.title(),
                request.sourceUrl(),
                request.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }

    // Retrieves all knowledge items owned by the authenticated user.
    @GetMapping
    public List<KnowledgeItemResponseDto> getAllKnowledgeItems() {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        return knowledgeItemService.getAllKnowledgeItems(userId)
                .stream()
                .map(KnowledgeItemResponseDto::from)
                .toList();
    }

    // Retrieves a knowledge item belonging to the authenticated user.
    @GetMapping("/{id}")
    public KnowledgeItemResponseDto getKnowledgeItemById(
            @PathVariable Long id
    ) {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        KnowledgeItem item = knowledgeItemService
                .getKnowledgeItemById(userId, id);

        return KnowledgeItemResponseDto.from(item);
    }

    // Updates a knowledge item owned by the authenticated user.
    @PutMapping("/{id}")
    public KnowledgeItemResponseDto updateKnowledgeItem(
            @PathVariable Long id,
            @Valid @RequestBody KnowledgeItemRequestDto request
    ) {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        KnowledgeItem item = knowledgeItemService.updateKnowledgeItem(
                userId,
                id,
                request.title(),
                request.sourceUrl(),
                request.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }

    // Deletes a knowledge item owned by the authenticated user.
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteKnowledgeItem(@PathVariable Long id) {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        knowledgeItemService.deleteKnowledgeItem(userId, id);
    }
}