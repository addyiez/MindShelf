package com.mindshelf.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.embedding.EmbeddingModel;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Verifies embedding generation, input validation and provider failure handling.
@ExtendWith(MockitoExtension.class)
class EmbeddingServiceTest {

    @Mock
    private EmbeddingModel embeddingModel;

    @InjectMocks
    private EmbeddingService embeddingService;

    // Verifies successful embedding generation for valid content.
    @Test
    void shouldGenerateEmbedding() {

        String content =
                "Spring Boot simplifies Java development";

        float[] expectedEmbedding = {
                0.12f, 0.45f, 0.78f
        };

        when(embeddingModel.embed(content))
                .thenReturn(expectedEmbedding);

        float[] result =
                embeddingService.generateEmbedding(content);

        assertArrayEquals(expectedEmbedding, result);

        verify(embeddingModel).embed(content);
    }

    // Verifies that empty content is rejected before model execution.
    @Test
    void shouldRejectEmptyContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> embeddingService.generateEmbedding("")
        );

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that whitespace-only content is rejected.
    @Test
    void shouldRejectBlankContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> embeddingService.generateEmbedding("   ")
        );

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that null content is rejected.
    @Test
    void shouldRejectNullContent() {

        assertThrows(
                IllegalArgumentException.class,
                () -> embeddingService.generateEmbedding(null)
        );

        verifyNoInteractions(embeddingModel);
    }

    // Verifies that embedding provider failures propagate to the caller.
    @Test
    void shouldPropagateEmbeddingModelFailure() {

        String content = "Spring Boot";

        when(embeddingModel.embed(content))
                .thenThrow(new RuntimeException(
                        "Embedding API unavailable"
                ));

        assertThrows(
                RuntimeException.class,
                () -> embeddingService.generateEmbedding(content)
        );

        verify(embeddingModel).embed(content);
    }
}