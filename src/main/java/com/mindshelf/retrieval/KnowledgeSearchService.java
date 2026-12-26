package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Handles semantic search across a user's indexed knowledge items.
@Service
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeSearchService {

    private static final String USER_ID = "userId";

    private static final String KNOWLEDGE_ITEM_ID =
            "knowledgeItemId";

    private static final int SEARCH_MULTIPLIER = 3;

    private final VectorStore vectorStore;
    private final KnowledgeItemRepository knowledgeItemRepository;

    @Value("${mindshelf.search.similarity-threshold:0.60}")
    private double similarityThreshold = 0.60;

    // Retrieves and ranks relevant knowledge items owned by a user.
    public List<KnowledgeSearchResponseDto> search(
            Long userId,
            KnowledgeSearchRequestDto request
    ) {

        if (userId == null || userId <= 0) {

            throw new IllegalArgumentException(
                    "Valid user ID is required"
            );
        }

        String query = request.query().trim();

        int topK = request.topK();

        FilterExpressionBuilder filterBuilder =
                new FilterExpressionBuilder();

        SearchRequest searchRequest = SearchRequest.builder()
                .query(query)
                .topK(topK * SEARCH_MULTIPLIER)
                .similarityThreshold(similarityThreshold)
                .filterExpression(
                        filterBuilder.eq(USER_ID, userId).build()
                )
                .build();

        List<Document> documents =
                vectorStore.similaritySearch(searchRequest);

        if (documents == null || documents.isEmpty()) {

            return List.of();
        }

        Map<Long, Document> bestMatches =
                findBestMatches(userId, documents);

        if (bestMatches.isEmpty()) {

            return List.of();
        }

        List<KnowledgeItem> knowledgeItems =
                knowledgeItemRepository.findByIdInAndUserId(
                        bestMatches.keySet(),
                        userId
                );

        return knowledgeItems.stream()
                .filter(item -> item.getIndexingStatus()
                        == KnowledgeIndexingStatus.COMPLETED)
                .map(item -> mapToResponse(
                        item,
                        bestMatches.get(item.getId())
                ))
                .sorted(Comparator
                        .comparingDouble(
                                KnowledgeSearchResponseDto::similarityScore
                        )
                        .reversed()
                        .thenComparing(
                                KnowledgeSearchResponseDto::knowledgeItemId
                        ))
                .limit(topK)
                .toList();
    }

    // Retains the highest-scoring authorized chunk for each item.
    private Map<Long, Document> findBestMatches(
            Long userId,
            List<Document> documents
    ) {

        Map<Long, Document> bestMatches = new HashMap<>();

        for (Document document : documents) {

            if (document == null) {
                continue;
            }

            Long documentUserId =
                    extractMetadataId(document, USER_ID);

            if (!userId.equals(documentUserId)) {
                continue;
            }

            Long knowledgeItemId =
                    extractMetadataId(
                            document,
                            KNOWLEDGE_ITEM_ID
                    );

            Double score = document.getScore();

            if (knowledgeItemId == null
                    || score == null
                    || !Double.isFinite(score)
                    || score < similarityThreshold
                    || document.getText() == null
                    || document.getText().isBlank()) {

                continue;
            }

            Document existingMatch =
                    bestMatches.get(knowledgeItemId);

            if (existingMatch == null
                    || score > existingMatch.getScore()) {

                bestMatches.put(knowledgeItemId, document);
            }
        }

        return bestMatches;
    }

    // Extracts a valid positive identifier from vector metadata.
    private Long extractMetadataId(
            Document document,
            String metadataKey
    ) {

        Object value =
                document.getMetadata().get(metadataKey);

        if (value == null) {
            return null;
        }

        try {

            Long id = Long.valueOf(value.toString());

            return id > 0 ? id : null;

        } catch (NumberFormatException exception) {

            return null;
        }
    }

    // Converts an owned knowledge item and its best chunk into a response.
    private KnowledgeSearchResponseDto mapToResponse(
            KnowledgeItem item,
            Document document
    ) {

        return new KnowledgeSearchResponseDto(
                item.getId(),
                item.getTitle(),
                item.getSourceUrl(),
                document.getText(),
                document.getScore()
        );
    }
}