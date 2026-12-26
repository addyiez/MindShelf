package com.mindshelf.retrieval;

import com.mindshelf.knowledge.KnowledgeItem;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Splits knowledge content into chunks with ownership metadata.
@Service
public class KnowledgeChunkService {

    private static final int CHUNK_SIZE = 500;
    private static final int MIN_CHUNK_SIZE_CHARS = 350;
    private static final int MIN_CHUNK_LENGTH_TO_EMBED = 5;
    private static final int MAX_NUM_CHUNKS = 1000;
    private static final boolean KEEP_SEPARATOR = true;

    private final TokenTextSplitter textSplitter =
            TokenTextSplitter.builder()
                    .withChunkSize(CHUNK_SIZE)
                    .withMinChunkSizeChars(MIN_CHUNK_SIZE_CHARS)
                    .withMinChunkLengthToEmbed(MIN_CHUNK_LENGTH_TO_EMBED)
                    .withMaxNumChunks(MAX_NUM_CHUNKS)
                    .withKeepSeparator(KEEP_SEPARATOR)
                    .build();

    // Splits non-empty content into smaller indexable documents.
    public List<Document> chunkContent(String content) {

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException(
                    "Content must not be empty"
            );
        }

        Document document = new Document(content);

        return textSplitter.apply(List.of(document));
    }

    // Creates knowledge chunks containing item and owner metadata.
    public List<Document> chunkKnowledgeItem(
            KnowledgeItem knowledgeItem) {

        if (knowledgeItem == null) {
            throw new IllegalArgumentException(
                    "Knowledge item must not be null"
            );
        }

        if (knowledgeItem.getId() == null) {
            throw new IllegalArgumentException(
                    "Knowledge item must be persisted before chunking"
            );
        }

        if (knowledgeItem.getUser() == null
                || knowledgeItem.getUser().getId() == null
                || knowledgeItem.getUser().getId() <= 0) {

            throw new IllegalArgumentException(
                    "Knowledge item must have a valid owner before chunking"
            );
        }

        Long userId = knowledgeItem.getUser().getId();

        List<Document> chunks =
                chunkContent(knowledgeItem.getContent());

        List<Document> enrichedChunks = new ArrayList<>();

        for (int index = 0; index < chunks.size(); index++) {

            Document chunk = chunks.get(index);

            Map<String, Object> metadata =
                    new HashMap<>(chunk.getMetadata());

            metadata.put("userId", userId);
            metadata.put("knowledgeItemId", knowledgeItem.getId());
            metadata.put("title", knowledgeItem.getTitle());
            metadata.put("chunkIndex", index);
            metadata.put("totalChunks", chunks.size());

            if (knowledgeItem.getSourceUrl() != null
                    && !knowledgeItem.getSourceUrl().isBlank()) {

                metadata.put(
                        "sourceUrl",
                        knowledgeItem.getSourceUrl()
                );
            }

            enrichedChunks.add(
                    new Document(chunk.getText(), metadata)
            );
        }

        return enrichedChunks;
    }
}