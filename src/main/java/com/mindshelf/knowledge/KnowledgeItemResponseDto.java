package com.mindshelf.knowledge;

import java.time.Instant;

public record KnowledgeItemResponseDto(
        Long id,
        String title,
        String sourceUrl,
        String content,
        String summary,
        KnowledgeItemStatus status,
        KnowledgeIndexingStatus indexingStatus,
        Instant createdAt,
        Instant updatedAt
) {

    public static KnowledgeItemResponseDto from(KnowledgeItem item) {
        return new KnowledgeItemResponseDto(
                item.getId(),
                item.getTitle(),
                item.getSourceUrl(),
                item.getContent(),
                item.getSummary(),
                item.getStatus(),
                item.getIndexingStatus(),
                item.getCreatedAt(),
                item.getUpdatedAt()
        );
    }
}