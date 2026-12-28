package com.mindshelf.knowledge;

import com.mindshelf.auth.User;
import com.mindshelf.auth.UserRepository;
import com.mindshelf.auth.exception.UserNotFoundException;
import com.mindshelf.retrieval.KnowledgeIndexer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies knowledge operations and user-level access restrictions.
@ExtendWith(MockitoExtension.class)
class KnowledgeItemServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;
    private static final Long ITEM_ID = 10L;

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private KnowledgeProcessingService knowledgeProcessingService;

    @Mock
    private KnowledgeIndexer knowledgeIndexer;

    @Mock
    private UserRepository userRepository;

    @Mock
    private User owner;

    @InjectMocks
    private KnowledgeItemService knowledgeItemService;

    private KnowledgeItem item;

    // Creates a reusable knowledge item for service tests.
    @BeforeEach
    void setUp() {

        item = new KnowledgeItem(
                owner,
                "Java Guide",
                "https://example.com",
                "Java content"
        );

        item.setId(ITEM_ID);
    }

    // Verifies creation, ownership assignment and processing order.
    @Test
    void shouldCreateKnowledgeItem() {

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.of(owner));

        when(knowledgeItemRepository.save(any(KnowledgeItem.class)))
                .thenAnswer(invocation -> {
                    KnowledgeItem savedItem = invocation.getArgument(0);
                    savedItem.setId(ITEM_ID);
                    return savedItem;
                });

        when(knowledgeProcessingService.summarizeKnowledgeItem(
                any(KnowledgeItem.class)
        )).thenAnswer(invocation -> invocation.getArgument(0));

        when(knowledgeProcessingService.indexKnowledgeItem(
                any(KnowledgeItem.class)
        )).thenAnswer(invocation -> invocation.getArgument(0));

        KnowledgeItem result = knowledgeItemService.createKnowledgeItem(
                USER_ID,
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        assertNotNull(result);
        assertEquals(ITEM_ID, result.getId());
        assertSame(owner, result.getUser());
        assertEquals("Spring Boot Guide", result.getTitle());
        assertEquals("https://example.com", result.getSourceUrl());
        assertEquals("Learning Spring Boot", result.getContent());

        InOrder inOrder = inOrder(
                userRepository,
                knowledgeItemRepository,
                knowledgeProcessingService
        );

        inOrder.verify(userRepository).findById(USER_ID);

        inOrder.verify(knowledgeItemRepository).save(result);

        inOrder.verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(result);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(result);
    }

    // Verifies that indexing continues when summarization fails.
    @Test
    void shouldIndexKnowledgeItemEvenWhenSummarizationFails() {

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.of(owner));

        when(knowledgeItemRepository.save(any(KnowledgeItem.class)))
                .thenReturn(item);

        when(knowledgeProcessingService.summarizeKnowledgeItem(item))
                .thenAnswer(invocation -> {
                    item.setStatus(KnowledgeItemStatus.FAILED);
                    return item;
                });

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenReturn(item);

        KnowledgeItem result = knowledgeItemService.createKnowledgeItem(
                USER_ID,
                "Java Guide",
                "https://example.com",
                "Java content"
        );

        assertNotNull(result);
        assertSame(owner, result.getUser());
        assertEquals(KnowledgeItemStatus.FAILED, result.getStatus());
        assertNull(result.getSummary());

        verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(item);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    // Verifies that creation fails when the user does not exist.
    @Test
    void shouldRejectCreationWhenUserDoesNotExist() {

        when(userRepository.findById(USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                UserNotFoundException.class,
                () -> knowledgeItemService.createKnowledgeItem(
                        USER_ID,
                        "Java Guide",
                        null,
                        "Java content"
                )
        );

        verifyNoInteractions(
                knowledgeItemRepository,
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }

    // Verifies that listing uses the authenticated user's ID.
    @Test
    void shouldReturnAllKnowledgeItemsBelongingToUser() {

        List<KnowledgeItem> items = List.of(
                new KnowledgeItem(owner, "Java", null, "Java content"),
                new KnowledgeItem(owner, "Spring", null, "Spring content")
        );

        when(knowledgeItemRepository.findByUserId(USER_ID))
                .thenReturn(items);

        List<KnowledgeItem> result =
                knowledgeItemService.getAllKnowledgeItems(USER_ID);

        assertEquals(2, result.size());
        assertEquals(items, result);

        verify(knowledgeItemRepository).findByUserId(USER_ID);
        verify(knowledgeItemRepository, never()).findAll();
    }

    // Verifies that a user without saved knowledge receives an empty list.
    @Test
    void shouldReturnEmptyListWhenUserHasNoKnowledgeItems() {

        when(knowledgeItemRepository.findByUserId(OTHER_USER_ID))
                .thenReturn(List.of());

        List<KnowledgeItem> result =
                knowledgeItemService.getAllKnowledgeItems(OTHER_USER_ID);

        assertTrue(result.isEmpty());

        verify(knowledgeItemRepository).findByUserId(OTHER_USER_ID);
    }

    // Verifies retrieval using both knowledge item ID and owner ID.
    @Test
    void shouldReturnKnowledgeItemById() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        KnowledgeItem result =
                knowledgeItemService.getKnowledgeItemById(
                        USER_ID,
                        ITEM_ID
                );

        assertEquals(ITEM_ID, result.getId());
        assertEquals("Java Guide", result.getTitle());
        assertSame(owner, result.getUser());

        verify(knowledgeItemRepository)
                .findByIdAndUserId(ITEM_ID, USER_ID);

        verify(knowledgeItemRepository, never()).findById(anyLong());
    }

    // Verifies that title or content changes trigger full processing.
    @Test
    void shouldUpdateKnowledgeItem() {

        item.setSummary("Old summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        when(knowledgeItemRepository.save(item))
                .thenAnswer(invocation -> {

                    assertNull(item.getSummary());

                    assertEquals(
                            KnowledgeItemStatus.PENDING,
                            item.getStatus()
                    );

                    assertEquals(
                            KnowledgeIndexingStatus.PENDING,
                            item.getIndexingStatus()
                    );

                    return item;
                });

        when(knowledgeProcessingService.summarizeKnowledgeItem(item))
                .thenReturn(item);

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenReturn(item);

        KnowledgeItem result = knowledgeItemService.updateKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Updated Title",
                "https://new.example.com",
                "Updated content"
        );

        assertEquals("Updated Title", result.getTitle());
        assertEquals("https://new.example.com", result.getSourceUrl());
        assertEquals("Updated content", result.getContent());
        assertSame(owner, result.getUser());

        InOrder inOrder = inOrder(
                knowledgeItemRepository,
                knowledgeProcessingService
        );

        inOrder.verify(knowledgeItemRepository)
                .findByIdAndUserId(ITEM_ID, USER_ID);

        inOrder.verify(knowledgeItemRepository).save(item);

        inOrder.verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(item);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    // Verifies that URL-only changes preserve the existing summary.
    @Test
    void shouldOnlyReindexWhenSourceUrlChanges() {

        item.setSummary("Existing summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        when(knowledgeItemRepository.save(item))
                .thenReturn(item);

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenReturn(item);

        KnowledgeItem result = knowledgeItemService.updateKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Java Guide",
                "https://new.example.com",
                "Java content"
        );

        assertEquals("https://new.example.com", result.getSourceUrl());
        assertEquals("Existing summary", result.getSummary());
        assertEquals(KnowledgeItemStatus.COMPLETED, result.getStatus());

        assertEquals(
                KnowledgeIndexingStatus.PENDING,
                result.getIndexingStatus()
        );

        assertSame(owner, result.getUser());

        verify(knowledgeItemRepository).save(item);

        verify(knowledgeProcessingService, never())
                .summarizeKnowledgeItem(any(KnowledgeItem.class));

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    // Verifies that unchanged items do not trigger unnecessary AI calls.
    @Test
    void shouldSkipProcessingWhenNothingChanges() {

        item.setSummary("Existing summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        KnowledgeItem result = knowledgeItemService.updateKnowledgeItem(
                USER_ID,
                ITEM_ID,
                "Java Guide",
                "https://example.com",
                "Java content"
        );

        assertSame(item, result);
        assertEquals("Existing summary", result.getSummary());

        verify(knowledgeItemRepository, never())
                .save(any(KnowledgeItem.class));

        verifyNoInteractions(
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }

    // Verifies that owned vectors are deleted before the knowledge item.
    @Test
    void shouldDeleteKnowledgeItemAndVectors() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        knowledgeItemService.deleteKnowledgeItem(USER_ID, ITEM_ID);

        InOrder inOrder = inOrder(
                knowledgeIndexer,
                knowledgeItemRepository
        );

        inOrder.verify(knowledgeItemRepository)
                .findByIdAndUserId(ITEM_ID, USER_ID);

        inOrder.verify(knowledgeIndexer)
                .deleteKnowledgeItemVectors(USER_ID, ITEM_ID);

        inOrder.verify(knowledgeItemRepository).delete(item);
    }

    // Verifies that vector deletion failure prevents item deletion.
    @Test
    void shouldNotDeleteKnowledgeItemWhenVectorDeletionFails() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                USER_ID
        )).thenReturn(Optional.of(item));

        doThrow(new IllegalStateException("Vector deletion failed"))
                .when(knowledgeIndexer)
                .deleteKnowledgeItemVectors(USER_ID, ITEM_ID);

        assertThrows(
                IllegalStateException.class,
                () -> knowledgeItemService.deleteKnowledgeItem(
                        USER_ID,
                        ITEM_ID
                )
        );

        verify(knowledgeItemRepository, never())
                .delete(any(KnowledgeItem.class));
    }

    // Verifies that nonexistent knowledge items produce an exception.
    @Test
    void shouldThrowExceptionWhenKnowledgeItemDoesNotExist() {

        Long missingId = 99L;

        when(knowledgeItemRepository.findByIdAndUserId(
                missingId,
                USER_ID
        )).thenReturn(Optional.empty());

        assertThrows(
                KnowledgeItemNotFoundException.class,
                () -> knowledgeItemService.getKnowledgeItemById(
                        USER_ID,
                        missingId
                )
        );

        verifyNoInteractions(
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }

    // Verifies that another user cannot retrieve an owned item.
    @Test
    void shouldRejectRetrievalOfAnotherUsersKnowledgeItem() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                OTHER_USER_ID
        )).thenReturn(Optional.empty());

        assertThrows(
                KnowledgeItemNotFoundException.class,
                () -> knowledgeItemService.getKnowledgeItemById(
                        OTHER_USER_ID,
                        ITEM_ID
                )
        );

        verify(knowledgeItemRepository, never()).findById(anyLong());

        verifyNoInteractions(
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }

    // Verifies that another user cannot modify an owned item.
    @Test
    void shouldRejectUpdateOfAnotherUsersKnowledgeItem() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                OTHER_USER_ID
        )).thenReturn(Optional.empty());

        assertThrows(
                KnowledgeItemNotFoundException.class,
                () -> knowledgeItemService.updateKnowledgeItem(
                        OTHER_USER_ID,
                        ITEM_ID,
                        "Unauthorized Update",
                        null,
                        "Unauthorized content"
                )
        );

        verify(knowledgeItemRepository, never())
                .save(any(KnowledgeItem.class));

        verify(knowledgeItemRepository, never()).findById(anyLong());

        verifyNoInteractions(
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }

    // Verifies that another user cannot delete an owned item or its vectors.
    @Test
    void shouldRejectDeletionOfAnotherUsersKnowledgeItem() {

        when(knowledgeItemRepository.findByIdAndUserId(
                ITEM_ID,
                OTHER_USER_ID
        )).thenReturn(Optional.empty());

        assertThrows(
                KnowledgeItemNotFoundException.class,
                () -> knowledgeItemService.deleteKnowledgeItem(
                        OTHER_USER_ID,
                        ITEM_ID
                )
        );

        verify(knowledgeItemRepository, never())
                .delete(any(KnowledgeItem.class));

        verify(knowledgeItemRepository, never()).findById(anyLong());

        verifyNoInteractions(
                knowledgeProcessingService,
                knowledgeIndexer
        );
    }
}