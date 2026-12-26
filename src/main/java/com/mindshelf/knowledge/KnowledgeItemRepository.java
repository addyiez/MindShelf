package com.mindshelf.knowledge;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

// Provides database operations for user-owned knowledge items.
public interface KnowledgeItemRepository
        extends JpaRepository<KnowledgeItem, Long> {

    // Retrieves all knowledge items belonging to a user.
    List<KnowledgeItem> findByUserId(Long userId);

    // Retrieves a knowledge item belonging to a specific user.
    Optional<KnowledgeItem> findByIdAndUserId(
            Long id,
            Long userId
    );

    // Retrieves multiple knowledge items belonging to a user.
    List<KnowledgeItem> findByIdInAndUserId(
            Collection<Long> ids,
            Long userId
    );

    // Retrieves owned knowledge items requiring background indexing.
    List<KnowledgeItem>
    findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
            KnowledgeIndexingStatus indexingStatus
    );
}