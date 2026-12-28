package com.mindshelf.retrieval;

import com.mindshelf.auth.User;
import com.mindshelf.knowledge.KnowledgeItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies vector indexing, ownership validation and user-scoped deletion.
@ExtendWith(MockitoExtension.class)
class KnowledgeIndexingServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;
    private static final Long ITEM_ID = 1L;

    @Mock
    private KnowledgeChunkService knowledgeChunkService;

    @Mock
    private VectorStore vectorStore;

    @Mock
    private User owner;

    @InjectMocks
    private KnowledgeIndexingService knowledgeIndexingService;

    private KnowledgeItem knowledgeItem;

    // Creates a reusable knowledge item before each test.
    @BeforeEach
    void setUp() {

        knowledgeItem = new KnowledgeItem(
                owner,
                "Spring Boot",
                "https://spring.io",
                "Spring Boot simplifies Java development."
        );

        knowledgeItem.setId(ITEM_ID);
    }

    // Creates the expected user-scoped vector deletion filter.
    private Filter.Expression createExpectedFilter(
            Long userId,
            Long knowledgeItemId
    ) {

        FilterExpressionBuilder builder =
                new FilterExpressionBuilder();

        return builder.and(
                builder.eq("userId", userId),
                builder.eq("knowledgeItemId", knowledgeItemId)
        ).build();
    }

    // Creates sample chunks containing ownership metadata.
    private List<Document> createTestChunks() {

        return List.of(
                new Document(
                        "Spring Boot simplifies Java development.",
                        Map.of(
                                "userId", USER_ID,
                                "knowledgeItemId", ITEM_ID
                        )
                )
        );
    }

    // Verifies chunking, scoped deletion and vector insertion order.
    @Test
    void shouldIndexKnowledgeItemSuccessfully() {

        when(owner.getId()).thenReturn(USER_ID);

        List<Document> chunks = createTestChunks();

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(chunks);

        knowledgeIndexingService.indexKnowledgeItem(
                knowledgeItem
        );

        InOrder inOrder = inOrder(
                knowledgeChunkService,
                vectorStore
        );

        inOrder.verify(knowledgeChunkService)
                .chunkKnowledgeItem(knowledgeItem);

        inOrder.verify(vectorStore)
                .delete(createExpectedFilter(USER_ID, ITEM_ID));

        inOrder.verify(vectorStore).add(chunks);

        verifyNoMoreInteractions(vectorStore);
    }

    // Verifies that vector deletion uses both ownership identifiers.
    @Test
    void shouldDeleteKnowledgeItemVectors() {

        knowledgeIndexingService.deleteKnowledgeItemVectors(
                USER_ID,
                ITEM_ID
        );

        verify(vectorStore)
                .delete(createExpectedFilter(USER_ID, ITEM_ID));

        verifyNoMoreInteractions(vectorStore);
    }

    // Verifies that null knowledge items are rejected.
    @Test
    void shouldRejectNullKnowledgeItem() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(null)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that knowledge items without an ID are rejected.
    @Test
    void shouldRejectUnpersistedKnowledgeItem() {

        knowledgeItem.setId(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that null item IDs are rejected during deletion.
    @Test
    void shouldRejectNullKnowledgeItemIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(USER_ID, null)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that empty chunks do not trigger vector operations.
    @Test
    void shouldRejectEmptyChunks() {

        when(owner.getId()).thenReturn(USER_ID);

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(List.of());

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that vector insertion failures are wrapped correctly.
    @Test
    void shouldHandleVectorInsertionFailure() {

        when(owner.getId()).thenReturn(USER_ID);

        List<Document> chunks = createTestChunks();

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(chunks);

        RuntimeException failure =
                new RuntimeException("Embedding generation failed");

        doThrow(failure)
                .when(vectorStore).add(chunks);

        KnowledgeIndexingException exception = assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        assertEquals(
                "Failed to index knowledge item: 1",
                exception.getMessage()
        );

        assertSame(failure, exception.getCause());

        verify(vectorStore)
                .delete(createExpectedFilter(USER_ID, ITEM_ID));

        verify(vectorStore).add(chunks);
    }

    // Verifies that vector deletion failures are wrapped correctly.
    @Test
    void shouldHandleVectorDeletionFailure() {

        RuntimeException failure =
                new RuntimeException("Database unavailable");

        doThrow(failure)
                .when(vectorStore)
                .delete(createExpectedFilter(USER_ID, ITEM_ID));

        KnowledgeIndexingException exception = assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(USER_ID, ITEM_ID)
        );

        assertSame(failure, exception.getCause());
    }

    // Verifies that failed deletion prevents new vector insertion.
    @Test
    void shouldNotInsertVectorsWhenDeletionFails() {

        when(owner.getId()).thenReturn(USER_ID);

        List<Document> chunks = createTestChunks();

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(chunks);

        doThrow(new RuntimeException("Deletion failed"))
                .when(vectorStore)
                .delete(createExpectedFilter(USER_ID, ITEM_ID));

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verify(vectorStore, never()).add(anyList());
    }

    // Verifies that knowledge items with zero IDs are rejected.
    @Test
    void shouldRejectKnowledgeItemWithZeroId() {

        knowledgeItem.setId(0L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that knowledge items with negative IDs are rejected.
    @Test
    void shouldRejectKnowledgeItemWithNegativeId() {

        knowledgeItem.setId(-1L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that knowledge items without owners cannot be indexed.
    @Test
    void shouldRejectKnowledgeItemWithoutOwner() {

        KnowledgeItem unownedItem = mock(KnowledgeItem.class);

        when(unownedItem.getId()).thenReturn(ITEM_ID);

        when(unownedItem.getUser()).thenReturn(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(unownedItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that owners without IDs cannot have indexed knowledge.
    @Test
    void shouldRejectKnowledgeItemWithNullOwnerId() {

        when(owner.getId()).thenReturn(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that an owner ID of zero is rejected.
    @Test
    void shouldRejectKnowledgeItemWithZeroOwnerId() {

        when(owner.getId()).thenReturn(0L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that negative owner IDs are rejected.
    @Test
    void shouldRejectKnowledgeItemWithNegativeOwnerId() {

        when(owner.getId()).thenReturn(-1L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoIndexingInteractions();
    }

    // Verifies that deletion requires a nonnull user ID.
    @Test
    void shouldRejectNullUserIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(null, ITEM_ID)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that deletion rejects a user ID of zero.
    @Test
    void shouldRejectZeroUserIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(0L, ITEM_ID)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that deletion rejects negative user IDs.
    @Test
    void shouldRejectNegativeUserIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(-1L, ITEM_ID)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that deletion rejects an item ID of zero.
    @Test
    void shouldRejectZeroKnowledgeItemIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(USER_ID, 0L)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that deletion rejects negative knowledge item IDs.
    @Test
    void shouldRejectNegativeKnowledgeItemIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(USER_ID, -1L)
        );

        verifyNoInteractions(vectorStore);
    }

    // Verifies that different users receive distinct deletion filters.
    @Test
    void shouldUseDifferentDeletionFiltersForDifferentUsers() {

        knowledgeIndexingService.deleteKnowledgeItemVectors(
                USER_ID,
                ITEM_ID
        );

        knowledgeIndexingService.deleteKnowledgeItemVectors(
                OTHER_USER_ID,
                ITEM_ID
        );

        Filter.Expression firstFilter =
                createExpectedFilter(USER_ID, ITEM_ID);

        Filter.Expression secondFilter =
                createExpectedFilter(OTHER_USER_ID, ITEM_ID);

        assertNotEquals(firstFilter, secondFilter);

        verify(vectorStore).delete(firstFilter);

        verify(vectorStore).delete(secondFilter);

        verifyNoMoreInteractions(vectorStore);
    }

    // Verifies that reindexing uses the knowledge item's actual owner.
    @Test
    void shouldUseActualOwnerIdWhenReindexing() {

        when(owner.getId()).thenReturn(OTHER_USER_ID);

        List<Document> chunks = List.of(
                new Document(
                        "Spring Boot simplifies Java development.",
                        Map.of(
                                "userId", OTHER_USER_ID,
                                "knowledgeItemId", ITEM_ID
                        )
                )
        );

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(chunks);

        knowledgeIndexingService.indexKnowledgeItem(
                knowledgeItem
        );

        verify(vectorStore).delete(
                createExpectedFilter(OTHER_USER_ID, ITEM_ID)
        );

        verify(vectorStore, never()).delete(
                createExpectedFilter(USER_ID, ITEM_ID)
        );

        verify(vectorStore).add(chunks);

        verifyNoMoreInteractions(vectorStore);
    }

    // Verifies that invalid items never reach chunking or vector storage.
    private void verifyNoIndexingInteractions() {

        verifyNoInteractions(
                knowledgeChunkService,
                vectorStore
        );
    }
}