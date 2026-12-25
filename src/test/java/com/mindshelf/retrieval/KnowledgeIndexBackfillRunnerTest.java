package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import com.mindshelf.knowledge.KnowledgeProcessingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KnowledgeIndexBackfillRunnerTest {

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private KnowledgeProcessingService knowledgeProcessingService;

    @Mock
    private ApplicationArguments applicationArguments;

    @InjectMocks
    private KnowledgeIndexBackfillRunner knowledgeIndexBackfillRunner;

    @Test
    void shouldSkipProcessingWhenNoPendingItemsExist() {

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of());

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verifyNoInteractions(knowledgeProcessingService);
    }

    @Test
    void shouldIndexSinglePendingKnowledgeItem() {

        KnowledgeItem item =
                createPendingKnowledgeItem(1L, "Spring Boot");

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of(item));

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenAnswer(invocation -> {
                    item.setIndexingStatus(
                            KnowledgeIndexingStatus.COMPLETED
                    );
                    return item;
                });

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);

        verifyNoMoreInteractions(knowledgeProcessingService);
    }

    @Test
    void shouldIndexAllPendingKnowledgeItems() {

        KnowledgeItem firstItem =
                createPendingKnowledgeItem(1L, "Spring Boot");

        KnowledgeItem secondItem =
                createPendingKnowledgeItem(2L, "PostgreSQL");

        KnowledgeItem thirdItem =
                createPendingKnowledgeItem(3L, "Redis");

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of(
                        firstItem,
                        secondItem,
                        thirdItem
                ));

        when(knowledgeProcessingService
                .indexKnowledgeItem(any(KnowledgeItem.class)))
                .thenAnswer(invocation -> {

                    KnowledgeItem item =
                            invocation.getArgument(0);

                    item.setIndexingStatus(
                            KnowledgeIndexingStatus.COMPLETED
                    );

                    return item;
                });

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(thirdItem);

        verifyNoMoreInteractions(knowledgeProcessingService);
    }

    @Test
    void shouldContinueWhenIndexingStatusIsFailed() {

        KnowledgeItem firstItem =
                createPendingKnowledgeItem(1L, "Spring Boot");

        KnowledgeItem secondItem =
                createPendingKnowledgeItem(2L, "PostgreSQL");

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of(firstItem, secondItem));

        when(knowledgeProcessingService
                .indexKnowledgeItem(firstItem))
                .thenAnswer(invocation -> {

                    firstItem.setIndexingStatus(
                            KnowledgeIndexingStatus.FAILED
                    );

                    return firstItem;
                });

        when(knowledgeProcessingService
                .indexKnowledgeItem(secondItem))
                .thenAnswer(invocation -> {

                    secondItem.setIndexingStatus(
                            KnowledgeIndexingStatus.COMPLETED
                    );

                    return secondItem;
                });

        assertDoesNotThrow(() ->
                knowledgeIndexBackfillRunner.run(
                        applicationArguments
                )
        );

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);
    }

    @Test
    void shouldContinueWhenIndexingThrowsException() {

        KnowledgeItem firstItem =
                createPendingKnowledgeItem(1L, "Spring Boot");

        KnowledgeItem secondItem =
                createPendingKnowledgeItem(2L, "PostgreSQL");

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of(firstItem, secondItem));

        when(knowledgeProcessingService
                .indexKnowledgeItem(firstItem))
                .thenThrow(new RuntimeException(
                        "Embedding provider unavailable"
                ));

        when(knowledgeProcessingService
                .indexKnowledgeItem(secondItem))
                .thenAnswer(invocation -> {

                    secondItem.setIndexingStatus(
                            KnowledgeIndexingStatus.COMPLETED
                    );

                    return secondItem;
                });

        assertDoesNotThrow(() ->
                knowledgeIndexBackfillRunner.run(
                        applicationArguments
                )
        );

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);
    }

    @Test
    void shouldRetrieveOnlyPendingKnowledgeItems() {

        when(knowledgeItemRepository
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(List.of());

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verify(knowledgeItemRepository)
                .findByIndexingStatusOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                );

        verifyNoMoreInteractions(knowledgeItemRepository);

        verifyNoInteractions(knowledgeProcessingService);
    }

    private KnowledgeItem createPendingKnowledgeItem(
            Long id,
            String title
    ) {

        KnowledgeItem item = new KnowledgeItem(
                title,
                "https://example.com",
                "Sample knowledge content"
        );

        item.setId(id);

        item.setStatus(
                com.mindshelf.knowledge.KnowledgeItemStatus.COMPLETED
        );

        item.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        item.setSummary("Existing AI-generated summary");

        return item;
    }
}