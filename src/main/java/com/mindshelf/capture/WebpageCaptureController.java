package com.mindshelf.capture;

import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemResponseDto;
import com.mindshelf.knowledge.KnowledgeItemService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/capture")
public class WebpageCaptureController {

    private final WebpageContentExtractor webpageContentExtractor;
    private final KnowledgeItemService knowledgeItemService;

    public WebpageCaptureController(
            WebpageContentExtractor webpageContentExtractor,
            KnowledgeItemService knowledgeItemService
    ) {
        this.webpageContentExtractor = webpageContentExtractor;
        this.knowledgeItemService = knowledgeItemService;
    }

    @PostMapping("/webpage")
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeItemResponseDto captureWebpage(
            @Valid @RequestBody WebpageCaptureRequestDto request
    ) {
        WebpageContent webpage = webpageContentExtractor.extract(
                request.url()
        );

        KnowledgeItem item = knowledgeItemService.createKnowledgeItem(
                webpage.title(),
                webpage.url(),
                webpage.content()
        );

        return KnowledgeItemResponseDto.from(item);
    }
}
