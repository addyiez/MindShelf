package com.mindshelf.knowledge;

import com.mindshelf.ai.AiPromptService;
import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.retrieval.KnowledgeIndexer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KnowledgeProcessingServiceTest {

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private AiTextGenerator aiTextGenerator;

    @Mock
    private AiPromptService aiPromptService;

    @Mock
    private KnowledgeIndexer knowledgeIndexer;

    @InjectMocks
    private KnowledgeProcessingService knowledgeProcessingService;

    private KnowledgeItem item;

    private final List<KnowledgeItemStatus> summaryStates =
            new ArrayList<>();

    private final List<KnowledgeIndexingStatus> indexingStates =
            new ArrayList<>();

    @BeforeEach
    void setUp() {

        item = new KnowledgeItem(
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        item.setId(1L);

        when(knowledgeItemRepository.save(item))
                .thenAnswer(invocation -> {

                    summaryStates.add(item.getStatus());

                    indexingStates.add(item.getIndexingStatus());

                    return item;
                });
    }

    @Test
    void shouldSummarizeKnowledgeItemSuccessfully() {

        when(aiPromptService.buildSummaryPrompt(
                item.getTitle(),
                item.getContent()
        )).thenReturn("Generate a summary");

        when(aiTextGenerator.generateText("Generate a summary"))
                .thenReturn("  Spring Boot simplifies Java development.  ");

        KnowledgeItem result =
                knowledgeProcessingService.summarizeKnowledgeItem(item);

        assertNotNull(result);

        assertEquals(
                "Spring Boot simplifies Java development.",
                result.getSummary()
        );

        assertEquals(
                KnowledgeItemStatus.COMPLETED,
                result.getStatus()
        );

        assertEquals(
                List.of(
                        KnowledgeItemStatus.PROCESSING,
                        KnowledgeItemStatus.COMPLETED
                ),
                summaryStates
        );

        verify(knowledgeItemRepository, times(2)).save(item);

        verify(aiTextGenerator)
                .generateText("Generate a summary");

        verifyNoInteractions(knowledgeIndexer);
    }

    @Test
    void shouldMarkSummaryAsFailedWhenAiProviderFails() {

        when(aiPromptService.buildSummaryPrompt(
                item.getTitle(),
                item.getContent()
        )).thenReturn("Generate a summary");

        when(aiTextGenerator.generateText("Generate a summary"))
                .thenThrow(
                        new RuntimeException("AI provider unavailable")
                );

        KnowledgeItem result =
                knowledgeProcessingService.summarizeKnowledgeItem(item);

        assertNotNull(result);
        assertNull(result.getSummary());

        assertEquals(
                KnowledgeItemStatus.FAILED,
                result.getStatus()
        );

        assertEquals(
                List.of(
                        KnowledgeItemStatus.PROCESSING,
                        KnowledgeItemStatus.FAILED
                ),
                summaryStates
        );

        verify(knowledgeItemRepository, times(2)).save(item);

        verifyNoInteractions(knowledgeIndexer);
    }

    @Test
    void shouldMarkSummaryAsFailedWhenAiReturnsNull() {

        when(aiPromptService.buildSummaryPrompt(
                item.getTitle(),
                item.getContent()
        )).thenReturn("Generate a summary");

        when(aiTextGenerator.generateText("Generate a summary"))
                .thenReturn(null);

        KnowledgeItem result =
                knowledgeProcessingService.summarizeKnowledgeItem(item);

        assertNull(result.getSummary());

        assertEquals(
                KnowledgeItemStatus.FAILED,
                result.getStatus()
        );

        verify(knowledgeItemRepository, times(2)).save(item);
    }

    @Test
    void shouldMarkSummaryAsFailedWhenAiReturnsBlankText() {

        when(aiPromptService.buildSummaryPrompt(
                item.getTitle(),
                item.getContent()
        )).thenReturn("Generate a summary");

        when(aiTextGenerator.generateText("Generate a summary"))
                .thenReturn("    ");

        KnowledgeItem result =
                knowledgeProcessingService.summarizeKnowledgeItem(item);

        assertNull(result.getSummary());

        assertEquals(
                KnowledgeItemStatus.FAILED,
                result.getStatus()
        );

        verify(knowledgeItemRepository, times(2)).save(item);
    }

    @Test
    void shouldIndexKnowledgeItemSuccessfully() {

        item.setStatus(KnowledgeItemStatus.COMPLETED);

        item.setSummary("Spring Boot simplifies Java development.");

        KnowledgeItem result =
                knowledgeProcessingService.indexKnowledgeItem(item);

        assertNotNull(result);

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                result.getIndexingStatus()
        );

        assertEquals(
                List.of(
                        KnowledgeIndexingStatus.PROCESSING,
                        KnowledgeIndexingStatus.COMPLETED
                ),
                indexingStates
        );

        assertEquals(
                KnowledgeItemStatus.COMPLETED,
                result.getStatus()
        );

        assertEquals(
                "Spring Boot simplifies Java development.",
                result.getSummary()
        );

        verify(knowledgeIndexer).indexKnowledgeItem(item);

        verify(knowledgeItemRepository, times(2)).save(item);

        verifyNoInteractions(aiTextGenerator, aiPromptService);
    }

    @Test
    void shouldMarkIndexingAsFailedWhenIndexerFails() {

        item.setStatus(KnowledgeItemStatus.COMPLETED);

        item.setSummary("Existing summary");

        doThrow(new RuntimeException("Vector store unavailable"))
                .when(knowledgeIndexer)
                .indexKnowledgeItem(item);

        KnowledgeItem result =
                knowledgeProcessingService.indexKnowledgeItem(item);

        assertNotNull(result);

        assertEquals(
                KnowledgeIndexingStatus.FAILED,
                result.getIndexingStatus()
        );

        assertEquals(
                List.of(
                        KnowledgeIndexingStatus.PROCESSING,
                        KnowledgeIndexingStatus.FAILED
                ),
                indexingStates
        );

        assertEquals(
                KnowledgeItemStatus.COMPLETED,
                result.getStatus()
        );

        assertEquals("Existing summary", result.getSummary());

        verify(knowledgeIndexer).indexKnowledgeItem(item);

        verify(knowledgeItemRepository, times(2)).save(item);

        verifyNoInteractions(aiTextGenerator, aiPromptService);
    }

    @Test
    void shouldIndexKnowledgeItemEvenWhenSummaryHasFailed() {

        item.setStatus(KnowledgeItemStatus.FAILED);

        KnowledgeItem result =
                knowledgeProcessingService.indexKnowledgeItem(item);

        assertEquals(
                KnowledgeIndexingStatus.COMPLETED,
                result.getIndexingStatus()
        );

        assertEquals(
                KnowledgeItemStatus.FAILED,
                result.getStatus()
        );

        assertNull(result.getSummary());

        verify(knowledgeIndexer).indexKnowledgeItem(item);

        verify(knowledgeItemRepository, times(2)).save(item);

        verifyNoInteractions(aiTextGenerator, aiPromptService);
    }
}