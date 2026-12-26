package com.mindshelf.capture;

import com.mindshelf.auth.AuthenticatedUserProvider;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemResponseDto;
import com.mindshelf.knowledge.KnowledgeItemService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

// Exposes endpoints for capturing webpages into a user's knowledge library.
@RestController
@RequestMapping("/api/v1/capture")
@RequiredArgsConstructor
public class WebpageCaptureController {

    private final WebpageContentExtractor webpageContentExtractor;
    private final KnowledgeItemService knowledgeItemService;
    private final AuthenticatedUserProvider authenticatedUserProvider;

    // Captures and processes a webpage for the authenticated user.
    @PostMapping("/webpage")
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeItemResponseDto captureWebpage(
            @Valid @RequestBody WebpageCaptureRequestDto request
    ) {

        Long userId = authenticatedUserProvider.getCurrentUserId();

        WebpageContent webpage = webpageContentExtractor.extract(
                request.url()
        );

        KnowledgeItem item = knowledgeItemService.createKnowledgeItem(
                userId,
                webpage.title(),
                webpage.url(),
                webpage.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }
}