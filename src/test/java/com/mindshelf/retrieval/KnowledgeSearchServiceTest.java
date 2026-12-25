package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KnowledgeSearchServiceTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @InjectMocks
    private KnowledgeSearchService knowledgeSearchService;

    @Test
    void shouldReturnMatchingKnowledgeItems() {

        KnowledgeItem item = createKnowledgeItem(
                1L,
                "Spring Boot"
        );

        Document document = createDocument(
                1L,
                "Spring Boot simplifies Java development.",
                0.95
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "Java development",
                        5
                );

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertEquals(1, results.size());

        KnowledgeSearchResponseDto result = results.getFirst();

        assertEquals(1L, result.knowledgeItemId());
        assertEquals("Spring Boot", result.title());
        assertEquals("https://example.com", result.sourceUrl());

        assertEquals(
                "Spring Boot simplifies Java development.",
                result.matchedContent()
        );

        assertEquals(0.95, result.similarityScore(), 0.0001);

        verify(vectorStore)
                .similaritySearch(any(SearchRequest.class));

        verify(knowledgeItemRepository).findAllById(any());
    }

    @Test
    void shouldRankResultsBySimilarityScore() {

        KnowledgeItem firstItem =
                createKnowledgeItem(1L, "Spring Boot");

        KnowledgeItem secondItem =
                createKnowledgeItem(2L, "Redis");

        KnowledgeItem thirdItem =
                createKnowledgeItem(3L, "PostgreSQL");

        List<Document> documents = List.of(
                createDocument(1L, "Spring content", 0.72),
                createDocument(2L, "Redis content", 0.96),
                createDocument(3L, "PostgreSQL content", 0.85)
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(documents);

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(
                        firstItem,
                        secondItem,
                        thirdItem
                ));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "Database performance",
                        5
                );

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertEquals(3, results.size());

        assertEquals(2L, results.get(0).knowledgeItemId());
        assertEquals(3L, results.get(1).knowledgeItemId());
        assertEquals(1L, results.get(2).knowledgeItemId());

        assertEquals(
                0.96,
                results.get(0).similarityScore(),
                0.0001
        );
    }

    @Test
    void shouldKeepHighestScoringChunkForSameKnowledgeItem() {

        KnowledgeItem item =
                createKnowledgeItem(1L, "Redis");

        List<Document> documents = List.of(
                createDocument(1L, "First chunk", 0.75),
                createDocument(1L, "Best matching chunk", 0.97),
                createDocument(1L, "Third chunk", 0.82)
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(documents);

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Caching", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertEquals(1, results.size());

        assertEquals(
                "Best matching chunk",
                results.getFirst().matchedContent()
        );

        assertEquals(
                0.97,
                results.getFirst().similarityScore(),
                0.0001
        );
    }

    @Test
    void shouldReturnEmptyListWhenNoDocumentsAreFound() {

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "Unknown topic",
                        5
                );

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    @Test
    void shouldIgnoreDocumentsWithoutKnowledgeItemId() {

        Document document = Document.builder()
                .text("Document without metadata")
                .score(0.90)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Java", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    @Test
    void shouldIgnoreInvalidKnowledgeItemId() {

        Document document = Document.builder()
                .text("Invalid metadata")
                .metadata(Map.of("knowledgeItemId", "invalid-id"))
                .score(0.90)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Java", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    @Test
    void shouldIgnoreDocumentsWithoutSimilarityScore() {

        Document document = Document.builder()
                .text("Document without similarity score")
                .metadata(Map.of("knowledgeItemId", 1L))
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Java", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    @Test
    void shouldExcludeDeletedKnowledgeItems() {

        Document document = createDocument(
                99L,
                "Deleted knowledge item content",
                0.95
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of());

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Java", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());

        verify(knowledgeItemRepository).findAllById(any());
    }

    @Test
    void shouldExcludePendingKnowledgeItems() {

        KnowledgeItem item =
                createKnowledgeItem(1L, "Spring Boot");

        item.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        Document document =
                createDocument(1L, "Spring content", 0.95);

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Spring", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());
    }

    @Test
    void shouldExcludeFailedKnowledgeItems() {

        KnowledgeItem item =
                createKnowledgeItem(1L, "Spring Boot");

        item.setIndexingStatus(
                KnowledgeIndexingStatus.FAILED
        );

        Document document =
                createDocument(1L, "Spring content", 0.95);

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto("Spring", 5);

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertTrue(results.isEmpty());
    }

    @Test
    void shouldRespectTopKLimit() {

        List<Document> documents = List.of(
                createDocument(1L, "Java content", 0.80),
                createDocument(2L, "Redis content", 0.95),
                createDocument(3L, "Spring content", 0.90)
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(documents);

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(
                        createKnowledgeItem(1L, "Java"),
                        createKnowledgeItem(2L, "Redis"),
                        createKnowledgeItem(3L, "Spring")
                ));

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "Backend development",
                        2
                );

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(request);

        assertEquals(2, results.size());

        assertEquals(2L, results.get(0).knowledgeItemId());
        assertEquals(3L, results.get(1).knowledgeItemId());
    }

    @Test
    void shouldTrimQueryAndOverFetchDocuments() {

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        KnowledgeSearchRequestDto request =
                new KnowledgeSearchRequestDto(
                        "   Redis caching   ",
                        5
                );

        knowledgeSearchService.search(request);

        ArgumentCaptor<SearchRequest> captor =
                ArgumentCaptor.forClass(SearchRequest.class);

        verify(vectorStore).similaritySearch(captor.capture());

        SearchRequest capturedRequest = captor.getValue();

        assertEquals(
                "Redis caching",
                capturedRequest.getQuery()
        );

        assertEquals(15, capturedRequest.getTopK());
    }

    private KnowledgeItem createKnowledgeItem(
            Long id,
            String title
    ) {

        KnowledgeItem item = new KnowledgeItem(
                title,
                "https://example.com",
                "Sample knowledge content"
        );

        item.setId(id);

        item.setIndexingStatus(
                KnowledgeIndexingStatus.COMPLETED
        );

        return item;
    }

    private Document createDocument(
            Long knowledgeItemId,
            String content,
            double score
    ) {

        return Document.builder()
                .text(content)
                .metadata(
                        Map.of(
                                "knowledgeItemId",
                                knowledgeItemId
                        )
                )
                .score(score)
                .build();
    }
    // Verifies that documents above the similarity threshold are returned.
    @Test
    void shouldReturnDocumentsAboveSimilarityThreshold() {

        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot",
                "https://spring.io",
                "Spring Boot simplifies Java development."
        );

        item.setId(1L);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        Document document = Document.builder()
                .text("Spring Boot simplifies Java development.")
                .metadata(Map.of("knowledgeItemId", 1L))
                .score(0.85)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(
                        new KnowledgeSearchRequestDto("Java development", 5)
                );

        assertEquals(1, results.size());
        assertEquals(0.85, results.getFirst().similarityScore(), 0.0001);
    }

    // Verifies that documents below the similarity threshold are excluded.
    @Test
    void shouldExcludeDocumentsBelowSimilarityThreshold() {

        Document document = Document.builder()
                .text("Example domain content")
                .metadata(Map.of("knowledgeItemId", 1L))
                .score(0.45)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(
                        new KnowledgeSearchRequestDto("Chocolate cake", 5)
                );

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that a document scoring exactly the threshold is accepted.
    @Test
    void shouldAcceptDocumentAtSimilarityThreshold() {

        KnowledgeItem item = new KnowledgeItem(
                "Spring Boot",
                "https://spring.io",
                "Java application development"
        );

        item.setId(1L);
        item.setIndexingStatus(KnowledgeIndexingStatus.COMPLETED);

        Document document = Document.builder()
                .text("Java application development")
                .metadata(Map.of("knowledgeItemId", 1L))
                .score(0.60)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(document));

        when(knowledgeItemRepository.findAllById(any()))
                .thenReturn(List.of(item));

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(
                        new KnowledgeSearchRequestDto("Java", 5)
                );

        assertEquals(1, results.size());
        assertEquals(0.60, results.getFirst().similarityScore(), 0.0001);
    }

    // Verifies that unrelated queries return an empty result list.
    @Test
    void shouldReturnEmptyListWhenAllDocumentsAreBelowThreshold() {

        Document firstDocument = Document.builder()
                .text("Example Domain")
                .metadata(Map.of("knowledgeItemId", 15L))
                .score(0.45)
                .build();

        Document secondDocument = Document.builder()
                .text("Spring Boot Guide")
                .metadata(Map.of("knowledgeItemId", 23L))
                .score(0.42)
                .build();

        Document thirdDocument = Document.builder()
                .text("PostgreSQL and pgvector")
                .metadata(Map.of("knowledgeItemId", 24L))
                .score(0.36)
                .build();

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(
                        firstDocument,
                        secondDocument,
                        thirdDocument
                ));

        List<KnowledgeSearchResponseDto> results =
                knowledgeSearchService.search(
                        new KnowledgeSearchRequestDto("Chocolate cake", 5)
                );

        assertTrue(results.isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that the configured threshold is passed to the vector store.
    @Test
    void shouldPassConfiguredSimilarityThresholdToVectorStore() {

        ReflectionTestUtils.setField(
                knowledgeSearchService,
                "similarityThreshold",
                0.70
        );

        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        knowledgeSearchService.search(
                new KnowledgeSearchRequestDto("Spring Boot", 5)
        );

        ArgumentCaptor<SearchRequest> requestCaptor =
                ArgumentCaptor.forClass(SearchRequest.class);

        verify(vectorStore).similaritySearch(requestCaptor.capture());

        SearchRequest capturedRequest = requestCaptor.getValue();

        assertEquals(
                0.70,
                capturedRequest.getSimilarityThreshold(),
                0.0001
        );
    }
}