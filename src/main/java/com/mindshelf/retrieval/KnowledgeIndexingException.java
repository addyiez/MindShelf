package com.mindshelf.retrieval;

public class KnowledgeIndexingException extends RuntimeException {

    public KnowledgeIndexingException(String message) {
        super(message);
    }

    public KnowledgeIndexingException(
            String message,
            Throwable cause) {

        super(message, cause);
    }
}