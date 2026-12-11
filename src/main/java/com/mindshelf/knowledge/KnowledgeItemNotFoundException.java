package com.mindshelf.knowledge;

public class KnowledgeItemNotFoundException extends RuntimeException {

    public KnowledgeItemNotFoundException(Long id) {
        super("Knowledge item not found with ID: " + id);
    }
}
