package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeIndexingStatus;
import com.mindshelf.knowledge.KnowledgeItem;
import com.mindshelf.knowledge.KnowledgeItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Handles semantic search across indexed knowledge items.
@Service
@Profile("!test")
@RequiredArgsConstructor
public class KnowledgeSearchService {

    private static final String KNOWLEDGE_ITEM_ID = "knowledgeItemId";
    private static final int SEARCH_MULTIPLIER = 3;

    private final VectorStore vectorStore;
    private final KnowledgeItemRepository knowledgeItemRepository;

    @Value("${mindshelf.search.similarity-threshold:0.60}")
    private double similarityThreshold = 0.60;

    // Retrieves and ranks relevant knowledge items by semantic similarity.
    public List<KnowledgeSearchResponseDto> search(
            KnowledgeSearchRequestDto request
    ) {
        String query = request.query().trim();
        int topK = request.topK();

        SearchRequest searchRequest = SearchRequest.builder()
                .query(query)
                .topK(topK * SEARCH_MULTIPLIER)
                .similarityThreshold(similarityThreshold)
                .build();

        List<Document> documents =
                vectorStore.similaritySearch(searchRequest);

        if (documents == null || documents.isEmpty()) {
            return List.of();
        }

        Map<Long, Document> bestMatches =
                findBestMatches(documents);

        if (bestMatches.isEmpty()) {
            return List.of();
        }

        List<KnowledgeItem> knowledgeItems =
                knowledgeItemRepository.findAllById(
                        bestMatches.keySet()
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

    // Retains the highest-scoring relevant chunk for each knowledge item.
    private Map<Long, Document> findBestMatches(
            List<Document> documents
    ) {
        Map<Long, Document> bestMatches = new HashMap<>();

        for (Document document : documents) {

            Long knowledgeItemId =
                    extractKnowledgeItemId(document);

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

    // Extracts the knowledge item ID from vector metadata.
    private Long extractKnowledgeItemId(Document document) {

        Object value =
                document.getMetadata().get(KNOWLEDGE_ITEM_ID);

        if (value == null) {
            return null;
        }

        try {
            return Long.valueOf(value.toString());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    // Converts a knowledge item and its best chunk into a search response.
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