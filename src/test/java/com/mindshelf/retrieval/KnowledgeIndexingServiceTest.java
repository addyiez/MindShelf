package com.mindshelf.retrieval;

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

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KnowledgeIndexingServiceTest {

    @Mock
    private KnowledgeChunkService knowledgeChunkService;

    @Mock
    private VectorStore vectorStore;

    @InjectMocks
    private KnowledgeIndexingService knowledgeIndexingService;

    private KnowledgeItem knowledgeItem;

    @BeforeEach
    void setUp() {

        knowledgeItem = new KnowledgeItem(
                "Spring Boot",
                "https://spring.io",
                "Spring Boot simplifies Java development."
        );

        knowledgeItem.setId(1L);
    }

    @Test
    void shouldIndexKnowledgeItemSuccessfully() {

        List<Document> chunks = List.of(
                new Document(
                        "Spring Boot simplifies Java development.",
                        Map.of("knowledgeItemId", 1L)
                )
        );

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
                .delete(any(Filter.Expression.class));

        inOrder.verify(vectorStore).add(chunks);
    }

    @Test
    void shouldDeleteKnowledgeItemVectors() {

        knowledgeIndexingService.deleteKnowledgeItemVectors(1L);

        verify(vectorStore)
                .delete(any(Filter.Expression.class));
    }

    @Test
    void shouldRejectNullKnowledgeItem() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(null)
        );

        verifyNoInteractions(
                knowledgeChunkService,
                vectorStore
        );
    }

    @Test
    void shouldRejectUnpersistedKnowledgeItem() {

        knowledgeItem.setId(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verifyNoInteractions(
                knowledgeChunkService,
                vectorStore
        );
    }

    @Test
    void shouldRejectNullKnowledgeItemIdForDeletion() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(null)
        );

        verifyNoInteractions(vectorStore);
    }

    @Test
    void shouldRejectEmptyChunks() {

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

    @Test
    void shouldHandleVectorInsertionFailure() {

        List<Document> chunks = List.of(
                new Document("Spring Boot content")
        );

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
    }

    @Test
    void shouldHandleVectorDeletionFailure() {

        doThrow(new RuntimeException("Database unavailable"))
                .when(vectorStore)
                .delete(any(Filter.Expression.class));

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .deleteKnowledgeItemVectors(1L)
        );
    }

    @Test
    void shouldNotInsertVectorsWhenDeletionFails() {

        List<Document> chunks = List.of(
                new Document("Spring Boot content")
        );

        when(knowledgeChunkService.chunkKnowledgeItem(
                knowledgeItem
        )).thenReturn(chunks);

        doThrow(new RuntimeException("Deletion failed"))
                .when(vectorStore)
                .delete(any(Filter.Expression.class));

        assertThrows(
                KnowledgeIndexingException.class,
                () -> knowledgeIndexingService
                        .indexKnowledgeItem(knowledgeItem)
        );

        verify(vectorStore, never()).add(anyList());
    }
}