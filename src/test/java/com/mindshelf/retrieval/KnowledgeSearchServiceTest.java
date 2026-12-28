package com.mindshelf.retrieval;

import com.mindshelf.auth.User;
import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies semantic search, result ranking and user-level isolation.
@ExtendWith(MockitoExtension.class)
class KnowledgeSearchServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long OTHER_USER_ID = 2L;

    private static final double SIMILARITY_THRESHOLD = 0.60;

    @Mock
    private VectorStore vectorStore;

    @Mock
    private KnowledgeItemRepository knowledgeItemRepository;

    @Mock
    private User owner;

    @InjectMocks
    private KnowledgeSearchService knowledgeSearchService;

    // Initializes the similarity threshold for unit testing.
    @BeforeEach
    void setUp() {

        ReflectionTestUtils.setField(
                knowledgeSearchService,
                "similarityThreshold",
                SIMILARITY_THRESHOLD
        );
    }

    // Verifies that matching knowledge items are returned.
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

        prepareDocuments(List.of(document));

        prepareKnowledgeItems(List.of(item));

        List<KnowledgeSearchResponseDto> results =
                search("Java development", 5);

        assertEquals(1, results.size());

        KnowledgeSearchResponseDto result = results.getFirst();

        assertEquals(1L, result.knowledgeItemId());

        assertEquals("Spring Boot", result.title());

        assertEquals("https://example.com", result.sourceUrl());

        assertEquals(
                "Spring Boot simplifies Java development.",
                result.matchedContent()
        );

        assertEquals(
                0.95,
                result.similarityScore(),
                0.0001
        );

        verify(vectorStore)
                .similaritySearch(any(SearchRequest.class));

        verify(knowledgeItemRepository)
                .findByIdInAndUserId(Set.of(1L), USER_ID);
    }

    // Verifies that results are ranked by descending similarity.
    @Test
    void shouldRankResultsBySimilarityScore() {

        prepareDocuments(List.of(
                createDocument(1L, "Spring content", 0.72),
                createDocument(2L, "Redis content", 0.96),
                createDocument(3L, "PostgreSQL content", 0.85)
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Spring Boot"),
                createKnowledgeItem(2L, "Redis"),
                createKnowledgeItem(3L, "PostgreSQL")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Database performance", 5);

        assertEquals(3, results.size());

        assertEquals(2L, results.get(0).knowledgeItemId());
        assertEquals(3L, results.get(1).knowledgeItemId());
        assertEquals(1L, results.get(2).knowledgeItemId());

        assertEquals(
                0.96,
                results.getFirst().similarityScore(),
                0.0001
        );
    }

    // Verifies that only the highest-scoring chunk is retained per item.
    @Test
    void shouldKeepHighestScoringChunkForSameKnowledgeItem() {

        prepareDocuments(List.of(
                createDocument(1L, "First chunk", 0.75),
                createDocument(1L, "Best matching chunk", 0.97),
                createDocument(1L, "Third chunk", 0.82)
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Redis")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Caching", 5);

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

    // Verifies that an empty vector result skips database retrieval.
    @Test
    void shouldReturnEmptyListWhenNoDocumentsAreFound() {

        prepareDocuments(List.of());

        assertTrue(search("Unknown topic", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that documents without item identifiers are ignored.
    @Test
    void shouldIgnoreDocumentsWithoutKnowledgeItemId() {

        Document document = Document.builder()
                .text("Document without item metadata")
                .metadata(Map.of("userId", USER_ID))
                .score(0.90)
                .build();

        prepareDocuments(List.of(document));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that malformed knowledge item identifiers are rejected.
    @Test
    void shouldIgnoreInvalidKnowledgeItemId() {

        Document document = Document.builder()
                .text("Invalid item metadata")
                .metadata(Map.of(
                        "userId", USER_ID,
                        "knowledgeItemId", "invalid-id"
                ))
                .score(0.90)
                .build();

        prepareDocuments(List.of(document));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that documents without similarity scores are ignored.
    @Test
    void shouldIgnoreDocumentsWithoutSimilarityScore() {

        Document document = Document.builder()
                .text("Document without similarity score")
                .metadata(Map.of(
                        "userId", USER_ID,
                        "knowledgeItemId", 1L
                ))
                .build();

        prepareDocuments(List.of(document));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that stale vectors cannot return deleted knowledge items.
    @Test
    void shouldExcludeDeletedKnowledgeItems() {

        prepareDocuments(List.of(
                createDocument(
                        99L,
                        "Deleted knowledge item content",
                        0.95
                )
        ));

        prepareKnowledgeItems(List.of());

        assertTrue(search("Java", 5).isEmpty());

        verify(knowledgeItemRepository)
                .findByIdInAndUserId(Set.of(99L), USER_ID);
    }

    // Verifies that pending knowledge items are excluded.
    @Test
    void shouldExcludePendingKnowledgeItems() {

        KnowledgeItem item =
                createKnowledgeItem(1L, "Spring Boot");

        item.setIndexingStatus(
                KnowledgeIndexingStatus.PENDING
        );

        prepareDocuments(List.of(
                createDocument(1L, "Spring content", 0.95)
        ));

        prepareKnowledgeItems(List.of(item));

        assertTrue(search("Spring", 5).isEmpty());
    }

    // Verifies that failed knowledge items are excluded.
    @Test
    void shouldExcludeFailedKnowledgeItems() {

        KnowledgeItem item =
                createKnowledgeItem(1L, "Spring Boot");

        item.setIndexingStatus(
                KnowledgeIndexingStatus.FAILED
        );

        prepareDocuments(List.of(
                createDocument(1L, "Spring content", 0.95)
        ));

        prepareKnowledgeItems(List.of(item));

        assertTrue(search("Spring", 5).isEmpty());
    }

    // Verifies that the requested result limit is respected.
    @Test
    void shouldRespectTopKLimit() {

        prepareDocuments(List.of(
                createDocument(1L, "Java content", 0.80),
                createDocument(2L, "Redis content", 0.95),
                createDocument(3L, "Spring content", 0.90)
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Java"),
                createKnowledgeItem(2L, "Redis"),
                createKnowledgeItem(3L, "Spring")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Backend development", 2);

        assertEquals(2, results.size());

        assertEquals(2L, results.get(0).knowledgeItemId());

        assertEquals(3L, results.get(1).knowledgeItemId());
    }

    // Verifies query trimming and vector over-fetching.
    @Test
    void shouldTrimQueryAndOverFetchDocuments() {

        prepareDocuments(List.of());

        search("   Redis caching   ", 5);

        SearchRequest capturedRequest = captureSearchRequest();

        assertEquals(
                "Redis caching",
                capturedRequest.getQuery()
        );

        assertEquals(15, capturedRequest.getTopK());
    }

    // Verifies that documents above the threshold are returned.
    @Test
    void shouldReturnDocumentsAboveSimilarityThreshold() {

        prepareDocuments(List.of(
                createDocument(
                        1L,
                        "Spring Boot simplifies Java development.",
                        0.85
                )
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Spring Boot")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Java development", 5);

        assertEquals(1, results.size());

        assertEquals(
                0.85,
                results.getFirst().similarityScore(),
                0.0001
        );
    }

    // Verifies that documents below the threshold are excluded.
    @Test
    void shouldExcludeDocumentsBelowSimilarityThreshold() {

        prepareDocuments(List.of(
                createDocument(
                        1L,
                        "Example domain content",
                        0.45
                )
        ));

        assertTrue(search("Chocolate cake", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that documents exactly at the threshold are accepted.
    @Test
    void shouldAcceptDocumentAtSimilarityThreshold() {

        prepareDocuments(List.of(
                createDocument(
                        1L,
                        "Java application development",
                        0.60
                )
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Spring Boot")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Java", 5);

        assertEquals(1, results.size());

        assertEquals(
                0.60,
                results.getFirst().similarityScore(),
                0.0001
        );
    }

    // Verifies that unrelated documents produce no search results.
    @Test
    void shouldReturnEmptyListWhenAllDocumentsAreBelowThreshold() {

        prepareDocuments(List.of(
                createDocument(15L, "Example Domain", 0.45),
                createDocument(23L, "Spring Boot Guide", 0.42),
                createDocument(24L, "PostgreSQL and pgvector", 0.36)
        ));

        assertTrue(search("Chocolate cake", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that the configured threshold reaches the vector store.
    @Test
    void shouldPassConfiguredSimilarityThresholdToVectorStore() {

        ReflectionTestUtils.setField(
                knowledgeSearchService,
                "similarityThreshold",
                0.70
        );

        prepareDocuments(List.of());

        search("Spring Boot", 5);

        SearchRequest capturedRequest = captureSearchRequest();

        assertEquals(
                0.70,
                capturedRequest.getSimilarityThreshold(),
                0.0001
        );
    }

    // Verifies that vector searches include the authenticated user's filter.
    @Test
    void shouldApplyUserIdFilterToVectorSearch() {

        prepareDocuments(List.of());

        search("Spring Boot", 5);

        SearchRequest capturedRequest = captureSearchRequest();

        FilterExpressionBuilder filterBuilder =
                new FilterExpressionBuilder();

        assertEquals(
                filterBuilder.eq("userId", USER_ID).build(),
                capturedRequest.getFilterExpression()
        );
    }

    // Verifies that different users receive different vector search filters.
    @Test
    void shouldApplyDifferentFilterForAnotherUser() {

        prepareDocuments(List.of());

        knowledgeSearchService.search(
                OTHER_USER_ID,
                new KnowledgeSearchRequestDto("Spring Boot", 5)
        );

        SearchRequest capturedRequest = captureSearchRequest();

        FilterExpressionBuilder filterBuilder =
                new FilterExpressionBuilder();

        assertEquals(
                filterBuilder.eq("userId", OTHER_USER_ID).build(),
                capturedRequest.getFilterExpression()
        );
    }

    // Verifies that documents belonging to another user are ignored.
    @Test
    void shouldIgnoreDocumentsBelongingToAnotherUser() {

        Document document = createDocument(
                OTHER_USER_ID,
                1L,
                "Another user's private content",
                0.99
        );

        prepareDocuments(List.of(document));

        assertTrue(search("Private content", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that documents without ownership metadata are ignored.
    @Test
    void shouldIgnoreDocumentsWithoutUserId() {

        Document document = Document.builder()
                .text("Document without ownership")
                .metadata(Map.of("knowledgeItemId", 1L))
                .score(0.95)
                .build();

        prepareDocuments(List.of(document));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that malformed ownership identifiers are rejected.
    @Test
    void shouldIgnoreDocumentsWithInvalidUserId() {

        Document document = Document.builder()
                .text("Invalid ownership metadata")
                .metadata(Map.of(
                        "userId", "invalid-user",
                        "knowledgeItemId", 1L
                ))
                .score(0.95)
                .build();

        prepareDocuments(List.of(document));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that non-positive ownership identifiers are rejected.
    @Test
    void shouldIgnoreDocumentsWithNonPositiveUserId() {

        prepareDocuments(List.of(
                createDocument(0L, 1L, "Invalid owner", 0.95),
                createDocument(-1L, 2L, "Invalid owner", 0.96)
        ));

        assertTrue(search("Java", 5).isEmpty());

        verifyNoInteractions(knowledgeItemRepository);
    }

    // Verifies that mixed vector results retain only the current user's content.
    @Test
    void shouldReturnOnlyCurrentUserDocumentsFromMixedResults() {

        prepareDocuments(List.of(
                createDocument(
                        USER_ID,
                        1L,
                        "Current user's content",
                        0.85
                ),
                createDocument(
                        OTHER_USER_ID,
                        2L,
                        "Another user's private content",
                        0.99
                )
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Spring Boot")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Java development", 5);

        assertEquals(1, results.size());

        assertEquals(1L, results.getFirst().knowledgeItemId());

        assertEquals(
                "Current user's content",
                results.getFirst().matchedContent()
        );

        verify(knowledgeItemRepository)
                .findByIdInAndUserId(Set.of(1L), USER_ID);

        verifyNoMoreInteractions(knowledgeItemRepository);
    }

    // Verifies that foreign chunks cannot replace an owned item's best chunk.
    @Test
    void shouldNotSelectHigherScoringChunkFromAnotherUser() {

        prepareDocuments(List.of(
                createDocument(
                        USER_ID,
                        1L,
                        "Current user's valid chunk",
                        0.80
                ),
                createDocument(
                        OTHER_USER_ID,
                        1L,
                        "Another user's private chunk",
                        0.99
                )
        ));

        prepareKnowledgeItems(List.of(
                createKnowledgeItem(1L, "Spring Boot")
        ));

        List<KnowledgeSearchResponseDto> results =
                search("Java", 5);

        assertEquals(1, results.size());

        assertEquals(
                "Current user's valid chunk",
                results.getFirst().matchedContent()
        );

        assertEquals(
                0.80,
                results.getFirst().similarityScore(),
                0.0001
        );
    }

    // Verifies that matching vector metadata cannot bypass database ownership.
    @Test
    void shouldExcludeItemsNotOwnedByCurrentUserInDatabase() {

        prepareDocuments(List.of(
                createDocument(
                        USER_ID,
                        99L,
                        "Incorrectly assigned vector content",
                        0.99
                )
        ));

        when(knowledgeItemRepository.findByIdInAndUserId(
                Set.of(99L),
                USER_ID
        )).thenReturn(List.of());

        assertTrue(search("Java", 5).isEmpty());

        verify(knowledgeItemRepository)
                .findByIdInAndUserId(Set.of(99L), USER_ID);

        verifyNoMoreInteractions(knowledgeItemRepository);
    }

    // Verifies that searches without a user identifier are rejected.
    @Test
    void shouldRejectNullUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeSearchService.search(
                        null,
                        new KnowledgeSearchRequestDto("Java", 5)
                )
        );

        verifyNoInteractions(
                vectorStore,
                knowledgeItemRepository
        );
    }

    // Verifies that zero is rejected as a user identifier.
    @Test
    void shouldRejectZeroUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeSearchService.search(
                        0L,
                        new KnowledgeSearchRequestDto("Java", 5)
                )
        );

        verifyNoInteractions(
                vectorStore,
                knowledgeItemRepository
        );
    }

    // Verifies that negative user identifiers are rejected.
    @Test
    void shouldRejectNegativeUserId() {

        assertThrows(
                IllegalArgumentException.class,
                () -> knowledgeSearchService.search(
                        -1L,
                        new KnowledgeSearchRequestDto("Java", 5)
                )
        );

        verifyNoInteractions(
                vectorStore,
                knowledgeItemRepository
        );
    }

    // Configures the vector store to return simulated search results.
    private void prepareDocuments(List<Document> documents) {

        when(vectorStore.similaritySearch(
                any(SearchRequest.class)
        )).thenReturn(documents);
    }

    // Configures the repository to return user-owned knowledge items.
    private void prepareKnowledgeItems(List<KnowledgeItem> items) {

        when(knowledgeItemRepository.findByIdInAndUserId(
                anyCollection(),
                eq(USER_ID)
        )).thenReturn(items);
    }

    // Executes a semantic search for the current test user.
    private List<KnowledgeSearchResponseDto> search(
            String query,
            int topK
    ) {

        return knowledgeSearchService.search(
                USER_ID,
                new KnowledgeSearchRequestDto(query, topK)
        );
    }

    // Captures the search request passed to the vector store.
    private SearchRequest captureSearchRequest() {

        ArgumentCaptor<SearchRequest> captor =
                ArgumentCaptor.forClass(SearchRequest.class);

        verify(vectorStore).similaritySearch(captor.capture());

        return captor.getValue();
    }

    // Creates a completed knowledge item for the test user.
    private KnowledgeItem createKnowledgeItem(
            Long id,
            String title
    ) {

        KnowledgeItem item = new KnowledgeItem(
                owner,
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

    // Creates a vector document belonging to the current test user.
    private Document createDocument(
            Long knowledgeItemId,
            String content,
            double score
    ) {

        return createDocument(
                USER_ID,
                knowledgeItemId,
                content,
                score
        );
    }

    // Creates a vector document with explicit ownership metadata.
    private Document createDocument(
            Long userId,
            Long knowledgeItemId,
            String content,
            double score
    ) {

        return Document.builder()
                .text(content)
                .metadata(Map.of(
                        "userId", userId,
                        "knowledgeItemId", knowledgeItemId
                ))
                .score(score)
                .build();
    }
}