package com.mindshelf.rag;

// Represents a failure during RAG answer generation.
public class RagGenerationException extends RuntimeException {

    // Creates an exception with a descriptive error message.
    public RagGenerationException(String message) {
        super(message);
    }

    // Creates an exception while preserving the original failure.
    public RagGenerationException(
            String message,
            Throwable cause
    ) {
        super(message, cause);
    }
}