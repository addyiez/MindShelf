package com.mindshelf.knowledge;

import com.mindshelf.ai.AiPromptService;
import com.mindshelf.ai.AiTextGenerator;
import com.mindshelf.auth.User;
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

// Verifies knowledge summarization, indexing and ownership validation.
@ExtendWith(MockitoExtension.class)
class KnowledgeProcessingServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long ITEM_ID = 10L;

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private AiTextGenerator aiTextGenerator;

    @Mock
    private AiPromptService aiPromptService;

    @Mock
    private KnowledgeIndexer knowledgeIndexer;

    @Mock
    private User owner;

    @InjectMocks
    private KnowledgeProcessingService knowledgeProcessingService;

    private KnowledgeItem item;

    private final List<KnowledgeItemStatus> summaryStates =
            new ArrayList<>();

    private final List<KnowledgeIndexingStatus> indexingStates =
            new ArrayList<>();

    // Creates a reusable knowledge item before each test.
    @BeforeEach
    void setUp() {

        item = new KnowledgeItem(
                owner,
                "Spring Boot Guide",
                "https://example.com",
                "Learning Spring Boot"
        );

        item.setId(ITEM_ID);
    }

    // Configures a valid owner and captures persisted processing states.
    private void prepareValidProcessing() {

        when(owner.getId()).thenReturn(USER_ID);

        when(knowledgeItemRepository.save(item))
                .thenAnswer(invocation -> {

                    summaryStates.add(item.getStatus());

                    indexingStates.add(item.getIndexingStatus());

                    return item;
                });
    }

    // Verifies that AI-generated summaries are trimmed and saved.
    @Test
    void shouldSummarizeKnowledgeItemSuccessfully() {

        prepareValidProcessing();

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

        assertSame(owner, result.getUser());

        verify(knowledgeItemRepository, times(2)).save(item);

        verify(aiTextGenerator)
                .generateText("Generate a summary");

        verifyNoInteractions(knowledgeIndexer);
    }

    // Verifies that AI provider failures mark summarization as failed.
    @Test
    void shouldMarkSummaryAsFailedWhenAiProviderFails() {

        prepareValidProcessing();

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

    // Verifies that null AI responses are treated as failed summaries.
    @Test
    void shouldMarkSummaryAsFailedWhenAiReturnsNull() {

        prepareValidProcessing();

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

    // Verifies that blank AI responses are treated as failed summaries.
    @Test
    void shouldMarkSummaryAsFailedWhenAiReturnsBlankText() {

        prepareValidProcessing();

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

    // Verifies successful indexing without modifying the existing summary.
    @Test
    void shouldIndexKnowledgeItemSuccessfully() {

        prepareValidProcessing();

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

        assertSame(owner, result.getUser());

        verify(knowledgeIndexer).indexKnowledgeItem(item);

        verify(knowledgeItemRepository, times(2)).save(item);

        verifyNoInteractions(aiTextGenerator, aiPromptService);
    }

    // Verifies that indexing failures preserve the existing summary.
    @Test
    void shouldMarkIndexingAsFailedWhenIndexerFails() {

        prepareValidProcessing();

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

    // Verifies that indexing continues even when summarization has failed.
    @Test
    void shouldIndexKnowledgeItemEvenWhenSummaryHasFailed() {

        prepareValidProcessing();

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

    // Verifies that summarization rejects a null knowledge item.
    @Test
    void shouldRejectSummarizationWhenKnowledgeItemIsNull() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(null)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects a null knowledge item.
    @Test
    void shouldRejectIndexingWhenKnowledgeItemIsNull() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(null)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that summarization rejects an item without an ID.
    @Test
    void shouldRejectSummarizationWhenKnowledgeItemIdIsNull() {

        item.setId(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects an item without an ID.
    @Test
    void shouldRejectIndexingWhenKnowledgeItemIdIsNull() {

        item.setId(null);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that summarization rejects a nonpositive item ID.
    @Test
    void shouldRejectSummarizationWhenKnowledgeItemIdIsInvalid() {

        item.setId(0L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects a negative item ID.
    @Test
    void shouldRejectIndexingWhenKnowledgeItemIdIsInvalid() {

        item.setId(-1L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that summarization rejects an item without an owner.
    @Test
    void shouldRejectSummarizationWhenOwnerIsNull() {

        KnowledgeItem unownedItem = mock(KnowledgeItem.class);

        when(unownedItem.getId()).thenReturn(ITEM_ID);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(unownedItem)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects an item without an owner.
    @Test
    void shouldRejectIndexingWhenOwnerIsNull() {

        KnowledgeItem unownedItem = mock(KnowledgeItem.class);

        when(unownedItem.getId()).thenReturn(ITEM_ID);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(unownedItem)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that summarization rejects an owner without an ID.
    @Test
    void shouldRejectSummarizationWhenOwnerIdIsNull() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects an owner without an ID.
    @Test
    void shouldRejectIndexingWhenOwnerIdIsNull() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that summarization rejects a nonpositive owner ID.
    @Test
    void shouldRejectSummarizationWhenOwnerIdIsInvalid() {

        when(owner.getId()).thenReturn(0L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .summarizeKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that indexing rejects a negative owner ID.
    @Test
    void shouldRejectIndexingWhenOwnerIdIsInvalid() {

        when(owner.getId()).thenReturn(-1L);

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeProcessingService
                        .indexKnowledgeItem(item)
        );

        verifyNoProcessingInteractions();
    }

    // Verifies that invalid items never trigger processing operations.
    private void verifyNoProcessingInteractions() {

        verifyNoInteractions(
                knowledgeItemRepository,
                aiPromptService,
                aiTextGenerator,
                knowledgeIndexer
        );
    }
}