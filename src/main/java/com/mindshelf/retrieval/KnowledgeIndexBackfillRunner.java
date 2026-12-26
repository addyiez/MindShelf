package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import com.mindshelf.knowledge.KnowledgeProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;

// Reindexes pending knowledge items with assigned ownership.
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "mindshelf.indexing.backfill.enabled",
        havingValue = "true",
        matchIfMissing = false
)
public class KnowledgeIndexBackfillRunner implements ApplicationRunner {

    private final KnowledgeItemRepository knowledgeItemRepository;
    private final KnowledgeProcessingService knowledgeProcessingService;

    // Processes pending owned knowledge items during application startup.
    @Override
    public void run(ApplicationArguments args) {

        log.info("Starting ownership-aware knowledge indexing backfill");

        List<KnowledgeItem> pendingItems =
                knowledgeItemRepository
                        .findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
                                KnowledgeIndexingStatus.PENDING
                        );

        if (pendingItems.isEmpty()) {

            log.info("No pending owned knowledge items found");

            return;
        }

        log.info(
                "Found {} pending owned knowledge items",
                pendingItems.size()
        );

        int successful = 0;
        int failed = 0;

        for (KnowledgeItem item : pendingItems) {

            try {

                log.info(
                        "Indexing knowledge item with ID {}",
                        item.getId()
                );

                KnowledgeItem result =
                        knowledgeProcessingService.indexKnowledgeItem(item);

                if (result.getIndexingStatus()
                        == KnowledgeIndexingStatus.COMPLETED) {

                    successful++;

                    log.info(
                            "Successfully indexed knowledge item {}",
                            item.getId()
                    );

                } else {

                    failed++;

                    log.warn(
                            "Indexing failed for knowledge item {}",
                            item.getId()
                    );
                }

            } catch (Exception exception) {

                failed++;

                log.error(
                        "Unexpected error while indexing knowledge item {}",
                        item.getId(),
                        exception
                );
            }
        }

        log.info(
                "Knowledge indexing backfill finished. "
                        + "Total: {}, Successful: {}, Failed: {}",
                pendingItems.size(),
                successful,
                failed
        );
    }
}