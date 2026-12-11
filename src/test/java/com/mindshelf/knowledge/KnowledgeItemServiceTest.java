package com.mindshelf.knowledge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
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

    @InjectMocks
    private KnowledgeItemService knowledgeItemService;

    @Test
    void shouldCreateKnowledgeItem() {
        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        when(knowledgeItemRepository.save(any(KnowledgeItem.class)))
                .thenReturn(item);

        KnowledgeItem result = knowledgeItemService.createKnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        assertNotNull(result);
        assertEquals("Spring Boot Guide", result.getTitle());
        assertEquals(KnowledgeItemStatus.PENDING, result.getStatus());

        verify(knowledgeItemRepository).save(any(KnowledgeItem.class));
    }

    @Test
    void shouldReturnAllKnowledgeItems() {
        List<KnowledgeItem> items = List.of(
                new KnowledgeItem("Java", null, "Java content"),
                new KnowledgeItem("Spring", null, "Spring content")
        );

        when(knowledgeItemRepository.findAll()).thenReturn(items);

        List<KnowledgeItem> result =
                knowledgeItemService.getAllKnowledgeItems();

        assertEquals(2, result.size());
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

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        KnowledgeItem result =
                knowledgeItemService.getKnowledgeItemById(id);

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

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        when(knowledgeItemRepository.save(item))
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
        verify(knowledgeItemRepository).save(item);
    }

    @Test
    void shouldDeleteKnowledgeItem() {
        Long id = 1L;

        KnowledgeItem item = new KnowledgeItem(
                "Java Guide",
                null,
                "Java content"
        );

        when(knowledgeItemRepository.findById(id))
                .thenReturn(Optional.of(item));

        knowledgeItemService.deleteKnowledgeItem(id);

        verify(knowledgeItemRepository).findById(id);
        verify(knowledgeItemRepository).delete(item);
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
    }
}
