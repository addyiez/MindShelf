package com.mindshelf.support;

import com.mindshelf.rag.RagService;
import com.mindshelf.retrieval.KnowledgeSearchService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// Provides mocked search and RAG services for full application context tests.
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@MockitoBean(types = {
        KnowledgeSearchService.class,
        RagService.class
})
public @interface MockAiServices {
}