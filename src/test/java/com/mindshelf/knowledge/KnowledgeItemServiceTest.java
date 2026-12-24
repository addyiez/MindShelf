package com.mindshelf.knowledge;

import com.mindshelf.retrieval.KnowledgeIndexer;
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

@ExtendWith(MockitoExtension.class)
class KnowledgeItemServiceTest {

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private KnowledgeProcessingService knowledgeProcessingService;

    @Mock
    private KnowledgeIndexer knowledgeIndexer;

    @InjectMocks
    private KnowledgeItemService knowledgeItemService;

    @Test
    void shouldCreateKnowledgeItem() {

        when(knowledgeItemRepository.save(any(KnowledgeItem.class)))
                .thenAnswer(invocation -> {
                    KnowledgeItem item = invocation.getArgument(0);
                    item.setId(1L);
                    return item;
                });

        when(knowledgeProcessingService.summarizeKnowledgeItem(
                any(KnowledgeItem.class)
        )).thenAnswer(invocation -> invocation.getArgument(0));

        when(knowledgeProcessingService.indexKnowledgeItem(
                any(KnowledgeItem.class)
        )).thenAnswer(invocation -> invocation.getArgument(0));

        KnowledgeItem result = knowledgeItemService.createKnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        assertNotNull(result);
        assertEquals(1L, result.getId());
        assertEquals("Spring Boot Guide", result.getTitle());
        assertEquals("https://example.com", result.getSourceUrl());
        assertEquals("Learning Spring Boot", result.getContent());

        InOrder inOrder = inOrder(
                knowledgeItemRepository,
                knowledgeProcessingService
        );

        inOrder.verify(knowledgeItemRepository).save(result);

        inOrder.verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(result);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(result);
    }

    @Test
    void shouldIndexKnowledgeItemEvenWhenSummarizationFails() {

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                null,
                "Java learning material"
        );

        item.setId(1L);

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
                "Java Guide",
                null,
                "Java learning material"
        );

        assertNotNull(result);
        assertEquals(KnowledgeItemStatus.FAILED, result.getStatus());
        assertNull(result.getSummary());

        verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(item);

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    @Test
    void shouldReturnAllKnowledgeItems() {

        List<KnowledgeItem> items = List.of(
                new KnowledgeItem("Java", null, "Java content"),
                new KnowledgeItem("Spring", null, "Spring content")
        );

        when(knowledgeItemRepository.findAll())
                .thenReturn(items);

        List<KnowledgeItem> result =
                knowledgeItemService.getAllKnowledgeItems();

        assertEquals(2, result.size());
        assertEquals(items, result);

        verify(knowledgeItemRepository).findAll();
    }

    @Test
    void shouldReturnKnowledgeItemById() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                null,
                "Java content"
        );

        item.setId(id);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        KnowledgeItem result =
                knowledgeItemService.getKnowledgeItemById(id);

        assertEquals(id, result.getId());
        assertEquals("Java Guide", result.getTitle());

        verify(knowledgeItemRepository).findById(id);
    }

    @Test
    void shouldUpdateKnowledgeItem() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Old Title",
                "https://old.example.com",
                "Old content"
        );

        item.setId(id);
        item.setSummary("Old summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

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
                id,
                "Updated Title",
                "https://new.example.com",
                "Updated content"
        );

        assertEquals("Updated Title", result.getTitle());
        assertEquals("https://new.example.com", result.getSourceUrl());
        assertEquals("Updated content", result.getContent());

        verify(knowledgeItemRepository).findById(id);

        InOrder inOrder = inOrder(
                knowledgeItemRepository,
                knowledgeProcessingService
        );

        inOrder.verify(knowledgeItemRepository).save(item);

        inOrder.verify(knowledgeProcessingService)
                .summarizeKnowledgeItem(item);

        inOrder.verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    @Test
    void shouldOnlyReindexWhenSourceUrlChanges() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                "https://old.example.com",
                "Java content"
        );

        item.setId(id);
        item.setSummary("Existing summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        when(knowledgeItemRepository.save(item))
                .thenReturn(item);

        when(knowledgeProcessingService.indexKnowledgeItem(item))
                .thenReturn(item);

        KnowledgeItem result = knowledgeItemService.updateKnowledgeItem(
                id,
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

        verify(knowledgeItemRepository).save(item);

        verify(knowledgeProcessingService, never())
                .summarizeKnowledgeItem(any(KnowledgeItem.class));

        verify(knowledgeProcessingService)
                .indexKnowledgeItem(item);
    }

    @Test
    void shouldSkipProcessingWhenNothingChanges() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                "https://example.com",
                "Java content"
        );

        item.setId(id);
        item.setSummary("Existing summary");
        item.setStatus(KnowledgeItemStatus.COMPLETED);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        KnowledgeItem result = knowledgeItemService.updateKnowledgeItem(
                id,
                "Java Guide",
                "https://example.com",
                "Java content"
        );

        assertSame(item, result);
        assertEquals("Existing summary", result.getSummary());

        verify(knowledgeItemRepository, never())
                .save(any(KnowledgeItem.class));

        verifyNoInteractions(knowledgeProcessingService);
        verifyNoInteractions(knowledgeIndexer);
    }

    @Test
    void shouldDeleteKnowledgeItemAndVectors() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                null,
                "Java content"
        );

        item.setId(id);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        knowledgeItemService.deleteKnowledgeItem(id);

        InOrder inOrder = inOrder(
                knowledgeIndexer,
                knowledgeItemRepository
        );

        inOrder.verify(knowledgeIndexer)
                .deleteKnowledgeItemVectors(id);

        inOrder.verify(knowledgeItemRepository)
                .delete(item);
    }

    @Test
    void shouldNotDeleteKnowledgeItemWhenVectorDeletionFails() {

        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                null,
                "Java content"
        );

        item.setId(id);

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        doThrow(new IllegalStateException("Vector deletion failed"))
                .when(knowledgeIndexer)
                .deleteKnowledgeItemVectors(id);

        assertThrows(
                IllegalStateException.class,
                () -> knowledgeItemService.deleteKnowledgeItem(id)
        );

        verify(knowledgeItemRepository, never())
                .delete(any(KnowledgeItem.class));
    }

    @Test
    void shouldThrowExceptionWhenKnowledgeItemDoesNotExist() {

        Long id = 99L;

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.empty());

        assertThrows(
                KnowledgeItemNotFoundException.class,
                () -> knowledgeItemService.getKnowledgeItemById(id)
        );

        verifyNoInteractions(knowledgeProcessingService);
        verifyNoInteractions(knowledgeIndexer);
    }
}