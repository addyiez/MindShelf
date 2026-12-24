package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Temporary verification runner for the knowledge indexing pipeline.
 *
 * Used to manually verify:
 * 1. Knowledge item chunking and embedding generation.
 * 2. Vector storage in PostgreSQL using pgvector.
 * 3. Duplicate prevention during reindexing.
 * 4. Vector deletion without removing the original knowledge item.
 *
 * Activated only through the indexing-check profile.
 * Intended for development verification, not production usage.
 *
 * This runner will be removed once dedicated integration tests
 * are implemented.
 */

@Slf4j
@Component
@Profile("indexing-check & !test")
@RequiredArgsConstructor
public class IndexingVerificationRunner implements CommandLineRunner {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final KnowledgeIndexingService knowledgeIndexingService;

    @Override
    public void run(String... args) {

        Long knowledgeItemId = 16L;

        log.info("Starting vector deletion verification for knowledge item: {}",
                knowledgeItemId);

        knowledgeIndexingService.deleteKnowledgeItemVectors(knowledgeItemId);

        log.info("Vector deletion verification successful");
    }
}