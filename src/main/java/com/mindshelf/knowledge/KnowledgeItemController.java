package com.mindshelf.knowledge;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/knowledge-items")
public class KnowledgeItemController {

    private final KnowledgeItemService knowledgeItemService;

    public KnowledgeItemController(KnowledgeItemService knowledgeItemService) {
        this.knowledgeItemService = knowledgeItemService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeItemResponseDto createKnowledgeItem(
            @Valid @RequestBody KnowledgeItemRequestDto request
    ) {
        KnowledgeItem item = knowledgeItemService.createKnowledgeItem(
                request.title(),
                request.sourceUrl(),
                request.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }

    @GetMapping
    public List<KnowledgeItemResponseDto> getAllKnowledgeItems() {
        return knowledgeItemService.getAllKnowledgeItems()
                .stream()
                .map(KnowledgeItemResponseDto::from)
                .toList();
    }

    @GetMapping("/{id}")
    public KnowledgeItemResponseDto getKnowledgeItemById(
            @PathVariable Long id
    ) {
        KnowledgeItem item = knowledgeItemService.getKnowledgeItemById(id);
        return KnowledgeItemResponseDto.from(item);
    }

    @PutMapping("/{id}")
    public KnowledgeItemResponseDto updateKnowledgeItem(
            @PathVariable Long id,
            @Valid @RequestBody KnowledgeItemRequestDto request
    ) {
        KnowledgeItem item = knowledgeItemService.updateKnowledgeItem(
                id,
                request.title(),
                request.sourceUrl(),
                request.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteKnowledgeItem(@PathVariable Long id) {
        knowledgeItemService.deleteKnowledgeItem(id);
    }
}
