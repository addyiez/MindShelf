package com.mindshelf.ai;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("!test")
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;

    public float[] generateEmbedding(String content) {

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException(
                    "Content must not be empty"
            );
        }

        return embeddingModel.embed(content);
    }
}