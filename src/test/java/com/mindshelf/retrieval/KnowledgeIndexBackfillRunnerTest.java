package com.mindshelf.retrieval;

import com.mindshelf.auth.User;
import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import com.mindshelf.knowledge.KnowledgeItemStatus;
import com.mindshelf.knowledge.KnowledgeProcessingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.ApplicationArguments;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies background indexing of pending knowledge items.
@ExtendWith(MockitoExtension.class)
class KnowledgeIndexBackfillRunnerTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private KnowledgeProcessingService knowledgeProcessingService;

    @Mock
    private ApplicationArguments applicationArguments;

    @InjectMocks
    private KnowledgeIndexBackfillRunner knowledgeIndexBackfillRunner;

    // Verifies that processing is skipped when no pending items exist.
    @Test
    void shouldSkipProcessingWhenNoPendingItemsExist() {

        preparePendingItems(List.of());

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verifyNoInteractions(knowledgeProcessingService);
    }

    // Verifies that a single pending knowledge item is indexed.
    @Test
    void shouldIndexSinglePendingKnowledgeItem() {

        KnowledgeItem item = createPendingKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot"
        );

        preparePendingItems(List.of(item));

        prepareSuccessfulIndexing(item);

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                item.getIndexingStatus()
        );

        verifyNoMoreInteractions(knowledgeProcessingService);
    }

    // Verifies that all pending knowledge items are indexed in order.
    @Test
    void shouldIndexAllPendingKnowledgeItems() {

        KnowledgeItem firstItem = createPendingKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot"
        );

        KnowledgeItem secondItem = createPendingKnowledgeItem(
                USER_ID,
                2L,
                "PostgreSQL"
        );

        KnowledgeItem thirdItem = createPendingKnowledgeItem(
                USER_ID,
                3L,
                "Redis"
        );

        preparePendingItems(List.of(
                firstItem,
                secondItem,
                thirdItem
        ));

        prepareSuccessfulIndexing(firstItem);

        prepareSuccessfulIndexing(secondItem);

        prepareSuccessfulIndexing(thirdItem);

        knowledgeIndexBackfillRunner.run(applicationArguments);

        InOrder inOrder = inOrder(knowledgeProcessingService);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(thirdItem);

        verifyNoMoreInteractions(knowledgeProcessingService);
    }

    // Verifies that failed indexing does not stop remaining items.
    @Test
    void shouldContinueWhenIndexingStatusIsFailed() {

        KnowledgeItem firstItem = createPendingKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot"
        );

        KnowledgeItem secondItem = createPendingKnowledgeItem(
                USER_ID,
                2L,
                "PostgreSQL"
        );

        preparePendingItems(List.of(firstItem, secondItem));

        when(knowledgeProcessingService
                .indexKnowledgeItem(firstItem))
                .thenAnswer(invocation -> {

                    firstItem.setIndexingStatus(
                            KnowledgeIndexingStatus.FAILED
                    );

                    return firstItem;
                });

        prepareSuccessfulIndexing(secondItem);

        assertDoesNotThrow(() ->
                knowledgeIndexBackfillRunner.run(
                        applicationArguments
                )
        );

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);

        assertEquals(
                KnowledgeIndexingStatus.FAILED,
                firstItem.getIndexingStatus()
        );

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                secondItem.getIndexingStatus()
        );
    }

    // Verifies that unexpected indexing exceptions do not stop the runner.
    @Test
    void shouldContinueWhenIndexingThrowsException() {

        KnowledgeItem firstItem = createPendingKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot"
        );

        KnowledgeItem secondItem = createPendingKnowledgeItem(
                USER_ID,
                2L,
                "PostgreSQL"
        );

        preparePendingItems(List.of(firstItem, secondItem));

        when(knowledgeProcessingService
                .indexKnowledgeItem(firstItem))
                .thenThrow(new RuntimeException(
                        "Embedding provider unavailable"
                ));

        prepareSuccessfulIndexing(secondItem);

        assertDoesNotThrow(() ->
                knowledgeIndexBackfillRunner.run(
                        applicationArguments
                )
        );

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                secondItem.getIndexingStatus()
        );
    }

    // Verifies that the runner requests only owned pending knowledge items.
    @Test
    void shouldRetrieveOnlyOwnedPendingKnowledgeItems() {

        preparePendingItems(List.of());

        knowledgeIndexBackfillRunner.run(applicationArguments);

        verify(knowledgeItemRepository)
                .findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                );

        verifyNoMoreInteractions(knowledgeItemRepository);

        verifyNoInteractions(knowledgeProcessingService);
    }

    // Verifies that background indexing preserves ownership across users.
    @Test
    void shouldIndexPendingKnowledgeItemsForDifferentUsers() {

        KnowledgeItem firstItem = createPendingKnowledgeItem(
                USER_ID,
                1L,
                "Spring Boot"
        );

        KnowledgeItem secondItem = createPendingKnowledgeItem(
                OTHER_USER_ID,
                2L,
                "PostgreSQL"
        );

        preparePendingItems(List.of(firstItem, secondItem));

        prepareSuccessfulIndexing(firstItem);

        prepareSuccessfulIndexing(secondItem);

        knowledgeIndexBackfillRunner.run(applicationArguments);

        InOrder inOrder = inOrder(knowledgeProcessingService);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(firstItem);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(secondItem);

        assertEquals(
                USER_ID,
                firstItem.getUser().getId()
        );

        assertEquals(
                OTHER_USER_ID,
                secondItem.getUser().getId()
        );

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                firstItem.getIndexingStatus()
        );

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                secondItem.getIndexingStatus()
        );

        verifyNoMoreInteractions(knowledgeProcessingService);
    }

    // Configures the repository to return owned pending knowledge items.
    private void preparePendingItems(List<KnowledgeItem> items) {

        when(knowledgeItemRepository
                .findByIndexingStatusAndUserIsNotNullOrderByIdAsc(
                        KnowledgeIndexingStatus.PENDING
                ))
                .thenReturn(items);
    }

    // Simulates successful indexing of a knowledge item.
    private void prepareSuccessfulIndexing(KnowledgeItem item) {

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenAnswer(invocation -> {

                    item.setIndexingStatus(
                            KnowledgeIndexingStatus.COMPLETED
                    );

                    return item;
                });
    }

    // Creates a pending knowledge item with a simulated owner.
    private KnowledgeItem createPendingKnowledgeItem(
            Long userId,
            Long id,
            String title
    ) {

        User owner = mock(User.class);

        KnowledgeItem item = new KnowledgeItem(
                owner,
                title,
                "https://example.com",
                "Sample knowledge content"
        );

        item.setId(id);

        item.setStatus(KnowledgeItemStatus.COMPLETED);

        item.setIndexingStatus(KnowledgeIndexingStatus.PENDING);

        item.setSummary("Existing AI-generated summary");

        // Allows owner IDs to be inspected only when required.
        lenient().when(owner.getId()).thenReturn(userId);

        return item;
    }
}